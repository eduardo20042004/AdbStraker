package com.revivelink.adb

import android.content.Context
import android.util.Log
import com.revivelink.data.AppLogBuffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import dadb.AdbKeyPair
import dadb.AdbShellResponse
import dadb.AdbShellStream
import dadb.AdbStream
import dadb.Dadb
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

class AdbManager(private val context: Context) {

    companion object {
        private const val TAG = "AdbManager"
        const val DEFAULT_IP = "192.168.0.145"
        const val DEFAULT_PORT = 5555
        // Unique per-app path so different controller apps on the same target
        // never interfere with each other (kill/push only touch OUR server).
        const val REMOTE_SERVER_PATH = "/data/local/tmp/adbstraker-scrcpy-server.jar"
        const val ABSTRACT_SOCKET_NAME = "localabstract:scrcpy"
    }

    private val connectionMutex = Mutex()

    @Volatile
    private var dadb: Dadb? = null

    @Volatile
    private var shellStream: AdbShellStream? = null

    @Volatile
    private var isServerPushed = false
    private val diagScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val serverTail = ArrayDeque<String>()
    private var serverStartedAtMs = 0L
    private val tailLock = Any()

    /** Últimas linhas impressas pelo server (diagnóstico de falhas). */
    fun serverOutputSummary(): String = synchronized(tailLock) {
        if (serverTail.isEmpty()) "" else serverTail.joinToString(" | ").take(400)
    }

    val isConnected: Boolean
        get() = dadb != null

    fun getOrCreateKeyPair(): AdbKeyPair {
        val privKey = File(context.filesDir, "adbkey")
        val pubKey = File(context.filesDir, "adbkey.pub")
        if (!privKey.exists() || !pubKey.exists()) {
            Log.d(TAG, "Generating new ADB 2048-bit RSA key pair...")
            AppLogBuffer.add(TAG, "Novo par de chaves RSA ADB de 2048 bits gerado")
            AdbKeyPair.generate(privKey, pubKey)
        }
        return AdbKeyPair.read(privKey, pubKey)
    }

    fun getKeyFingerprint(): String {
        return try {
            val pubKey = File(context.filesDir, "adbkey.pub")
            if (!pubKey.exists()) {
                getOrCreateKeyPair()
            }
            if (!pubKey.exists()) return "Não gerada"
            val digest = MessageDigest.getInstance("SHA-256").digest(pubKey.readBytes())
            digest.take(12).joinToString(":") { "%02X".format(it) }
        } catch (e: Throwable) {
            "Indisponível"
        }
    }

    suspend fun connect(host: String, port: Int = DEFAULT_PORT): Dadb = withContext(Dispatchers.IO) {
        connectionMutex.withLock {
            disconnectUnlocked()
            val keyPair = getOrCreateKeyPair()
            Log.d(TAG, "Connecting to ADB target $host:$port...")
            AppLogBuffer.add(TAG, "Conectando ao ADB $host:$port")
            var lastError: Throwable? = null
            for (attempt in 1..3) {
                try {
                    val instance = Dadb.create(host, port, keyPair)
                    dadb = instance
                    AppLogBuffer.add(TAG, "ADB conectado em $host:$port")
                    return@withContext instance
                } catch (e: Throwable) {
                    lastError = e
                    Log.w(TAG, "ADB connect attempt $attempt failed: ${e.message}")
                    if (attempt < 3) {
                        delay(350L * attempt)
                    }
                }
            }
            AppLogBuffer.add(TAG, "Falha ao conectar ADB: ${lastError?.message}", isError = true)
            throw lastError ?: IllegalStateException("Falha ao conectar ao alvo ADB $host:$port")
        }
    }

    suspend fun pushServerAsset(): Unit = withContext(Dispatchers.IO) {
        connectionMutex.withLock {
            if (isServerPushed) {
                Log.d(TAG, "scrcpy-server.jar already pushed to remote target, skipping file transfer.")
                return@withContext
            }
            val currentDadb = dadb ?: throw IllegalStateException("Não conectado ao ADB")

            val assetLength = context.assets.open("scrcpy-server.jar").use { it.available().toLong() }
            val localJar = File(context.cacheDir, "scrcpy-server.jar")
            if (!localJar.exists() || localJar.length() != assetLength) {
                context.assets.open("scrcpy-server.jar").use { input ->
                    FileOutputStream(localJar).use { output ->
                        input.copyTo(output)
                    }
                }
            }

            Log.d(TAG, "Pushing scrcpy-server.jar (${localJar.length()} bytes) to $REMOTE_SERVER_PATH...")
            AppLogBuffer.add(TAG, "Enviando scrcpy-server.jar (${localJar.length() / 1024} KB)")
            currentDadb.push(localJar, REMOTE_SERVER_PATH, 493, System.currentTimeMillis())
            isServerPushed = true
            Log.d(TAG, "scrcpy-server.jar successfully pushed to remote device.")
        }
    }

    suspend fun startServer(
        version: String = "4.1",
        maxSize: Int = 1280,
        bitRate: Int = 8000000,
        maxFps: Int = 30
    ): AdbShellStream = withContext(Dispatchers.IO) {
        connectionMutex.withLock {
            val currentDadb = dadb ?: throw IllegalStateException("Não conectado ao ADB")

            try {
                shellStream?.close()
            } catch (_: Exception) {}
            shellStream = null

            try {
                currentDadb.shell("pkill -f adbstraker-scrcpy-server.jar 2>/dev/null || true")
                delay(120)
            } catch (e: Exception) {
                Log.d(TAG, "Lingering scrcpy server cleanup: ${e.message}")
            }

            val cmd = ScrcpyServerCommand.build(
                version = version,
                maxSize = maxSize,
                bitRate = bitRate,
                maxFps = maxFps
            )

            Log.d(TAG, "Executing scrcpy-server shell command: $cmd")
            AppLogBuffer.add(TAG, "Iniciando servidor (${maxSize}px, ${maxFps}fps, ${bitRate / 1_000_000}Mbps)")
            val stream = currentDadb.openShell(cmd)
            shellStream = stream
            synchronized(tailLock) { serverTail.clear() }
            serverStartedAtMs = System.currentTimeMillis()
            startServerOutputWatcher(stream)
            stream
        }
    }


    /**
     * Drena continuamente a saída do server (evita bloqueio por buffer cheio).
     * Durante os primeiros 12 s loga tudo no app ("server: ...") — é onde
     * aparecem as causas reais de falha (ex.: "Unknown server option").
     */
    /**
     * Drena a saída do server (evita bloqueio por buffer cheio) e, se o
     * processo morrer nos primeiros 15 s, loga as linhas — é onde aparecem as
     * causas reais de falha (ex.: "Unknown server option: codec_options").
     */
    private fun startServerOutputWatcher(stream: AdbShellStream) {
        diagScope.launch {
            try {
                val resp: AdbShellResponse? = try {
                    stream.readAll()
                } catch (_: Exception) {
                    null
                }
                val elapsed = System.currentTimeMillis() - serverStartedAtMs
                val text = ((resp?.output?.toString() ?: "") + "\n" + (resp?.errorOutput?.toString() ?: ""))
                val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
                synchronized(tailLock) {
                    for (line in lines) {
                        if (serverTail.size >= 12) serverTail.removeFirst()
                        serverTail.addLast(line)
                    }
                }
                if (elapsed < 15_000) {
                    if (lines.isEmpty()) {
                        AppLogBuffer.add(TAG, "server: processo encerrou sem saída (${(elapsed / 1000.0).toInt()}s)", isError = true)
                    } else {
                        lines.take(10).forEach {
                            AppLogBuffer.add(TAG, "server: $it", isError = !it.contains("INFO"))
                        }
                        AppLogBuffer.add(TAG, "server: processo encerrou (${(elapsed / 1000.0).toInt()}s)", isError = true)
                    }
                }
            } catch (_: Exception) {
                // stream fechado pelo ciclo de vida normal da sessão
            }
        }
    }

    suspend fun openSocket(destination: String = ABSTRACT_SOCKET_NAME): AdbStream = withContext(Dispatchers.IO) {
        val currentDadb = dadb ?: throw IllegalStateException("Não conectado ao ADB")
        currentDadb.open(destination)
    }

    /**
     * Executa apenas comandos defensivos e estritamente somente leitura no dispositivo autorizado.
     */
    suspend fun runReadOnlyCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
        val trimmed = command.trim()
        val allowedPrefixes = listOf("getprop ", "settings get ", "getenforce", "ip -f inet addr show ")
        if (allowedPrefixes.none { trimmed == it || trimmed.startsWith(it) } ||
            trimmed.contains(';') || trimmed.contains('|') || trimmed.contains('&') || trimmed.contains('`')
        ) {
            return@withContext Result.failure(
                SecurityException("Comando bloqueado: apenas leitura defensiva é permitida.")
            )
        }
        val currentDadb = dadb
            ?: return@withContext Result.failure(IllegalStateException("Dispositivo não conectado via ADB"))
        try {
            val response = currentDadb.shell(trimmed)
            Result.success(response.allOutput.trim())
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Consulta silenciosamente o IP Wi-Fi/Hotspot do dispositivo conectado sem interromper o adbd.
     */
    suspend fun getWifiIpAddress(): String? = withContext(Dispatchers.IO) {
        val currentDadb = dadb ?: return@withContext null
        val ipRegex = Regex("""inet\s+([0-9]+\.[0-9]+\.[0-9]+\.[0-9]+)""")
        for (iface in listOf("wlan0", "wlan1", "ap0")) {
            try {
                val resp = currentDadb.shell("ip -f inet addr show $iface")
                val match = ipRegex.find(resp.allOutput)
                if (match != null) {
                    val ip = match.groupValues[1]
                    if (ip != "127.0.0.1" && ip.isNotBlank()) {
                        AppLogBuffer.add(TAG, "IP Wi-Fi detectado ($iface): $ip")
                        return@withContext ip
                    }
                }
            } catch (_: Throwable) {}
        }
        null
    }

    /**
     * Ativa ADB TCP/IP na porta indicada. ATENÇÃO: reiniciar adbd encerra a sessão USB atual.
     */
    suspend fun enableTcpIpMode(port: Int = DEFAULT_PORT): Result<String> = withContext(Dispatchers.IO) {
        val currentDadb = dadb
            ?: return@withContext Result.failure(IllegalStateException("Dispositivo não conectado via ADB"))
        val ip = getWifiIpAddress().orEmpty()
        try {
            try {
                currentDadb.open("tcpip:$port").close()
            } catch (_: Throwable) {
                currentDadb.shell("setprop service.adb.tcp.port $port; stop adbd; start adbd")
            }
            AppLogBuffer.add(TAG, "Modo TCP/IP ativado na porta $port" + if (ip.isNotBlank()) " ($ip)" else "")
            Result.success(ip)
        } catch (t: Throwable) {
            AppLogBuffer.add(TAG, "Falha ao ativar TCP/IP: ${t.message}", isError = true)
            Result.failure(t)
        }
    }

    /**
     * Grava a tela do dispositivo autorizado usando o `screenrecord` padrão do Android
     * e transfere o MP4 localmente, removendo o arquivo temporário do alvo em seguida.
     */
    suspend fun recordScreenAndPull(
        durationSeconds: Int,
        outputFile: File,
        onProgress: (String) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        val safeDuration = durationSeconds.coerceIn(5, 300)
        val remotePath = "/sdcard/adbstraker_rec_${System.currentTimeMillis()}.mp4"
        val currentDadb = dadb
            ?: return@withContext Result.failure(IllegalStateException("Dispositivo não conectado via ADB"))

        try {
            AppLogBuffer.add(TAG, "Gravando tela por ${safeDuration}s (screenrecord fallback)...")
            onProgress("Gravando ${safeDuration}s no dispositivo…")

            // Use a non-blocking shell stream and wait past the duration instead of
            // blocking shell(): dadb's read timeout (15 s) kills the whole multiplexed
            // ADB connection when screenrecord stays silent for long periods.
            val recStream = currentDadb.openShell("screenrecord --time-limit $safeDuration \"$remotePath\"")
            delay((safeDuration + 3) * 1000L)
            try { recStream.close() } catch (_: Exception) {}

            onProgress("Transferindo vídeo para armazenamento local…")
            outputFile.parentFile?.mkdirs()
            currentDadb.pull(outputFile, remotePath)

            try {
                currentDadb.shell("rm -f \"$remotePath\"")
            } catch (_: Exception) {}

            if (!outputFile.exists() || outputFile.length() == 0L) {
                return@withContext Result.failure(IllegalStateException("A gravação transferida está vazia"))
            }

            AppLogBuffer.add(TAG, "Gravação salva: ${outputFile.name} (${outputFile.length() / 1024} KB)")
            Result.success(outputFile)
        } catch (t: Throwable) {
            try {
                currentDadb.shell("rm -f \"$remotePath\"")
            } catch (_: Exception) {}
            AppLogBuffer.add(TAG, "Falha ao gravar/baixar: ${t.message}", isError = true)
            Result.failure(t)
        }
    }

    /**
     * Captura uma imagem PNG da tela do dispositivo autorizado conectado e transfere localmente.
     */
    suspend fun captureScreenshot(outputFile: File): Result<File> = withContext(Dispatchers.IO) {
        val currentDadb = dadb
            ?: return@withContext Result.failure(IllegalStateException("Dispositivo não conectado via ADB"))
        val remotePath = "/sdcard/adbstraker_shot_${System.currentTimeMillis()}.png"
        try {
            val res = currentDadb.shell("screencap -p \"$remotePath\"")
            if (res.exitCode != 0) {
                return@withContext Result.failure(IllegalStateException(res.allOutput.ifBlank { "screencap falhou" }))
            }
            outputFile.parentFile?.mkdirs()
            currentDadb.pull(outputFile, remotePath)
            try {
                currentDadb.shell("rm -f \"$remotePath\"")
            } catch (_: Exception) {}
            AppLogBuffer.add(TAG, "Captura salva: ${outputFile.name}")
            Result.success(outputFile)
        } catch (t: Throwable) {
            try {
                currentDadb.shell("rm -f \"$remotePath\"")
            } catch (_: Exception) {}
            AppLogBuffer.add(TAG, "Falha na captura: ${t.message}", isError = true)
            Result.failure(t)
        }
    }

    /**
     * Envia e instala um APK via ADB autorizado (`pm install -r -g`) e remove o arquivo temporário.
     */
    suspend fun installApk(
        localApkFile: File,
        onProgress: (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        val currentDadb = dadb
            ?: return@withContext Result.failure(IllegalStateException("Dispositivo não conectado via ADB"))
        if (!localApkFile.exists() || localApkFile.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("Arquivo APK inválido ou vazio."))
        }
        if (localApkFile.length() > com.revivelink.provisioning.CompanionProvisioner.MAX_APK_BYTES) {
            return@withContext Result.failure(IllegalArgumentException("APK excede o limite de segurança de 120 MB."))
        }

        val remotePath = "/data/local/tmp/adbstraker_install_${System.currentTimeMillis()}.apk"
        try {
            val sizeKb = (localApkFile.length() / 1024L).coerceAtLeast(1L)
            onProgress("Enviando APK (${sizeKb} KB) para o dispositivo…")
            AppLogBuffer.add(TAG, "Enviando APK (${sizeKb} KB) para instalação")
            currentDadb.push(localApkFile, remotePath, 420, System.currentTimeMillis())

            onProgress("Instalando APK no sistema (pm install)…")
            val installCmd = com.revivelink.provisioning.CompanionProvisioner.buildInstallCommand(remotePath)
            val resp = currentDadb.shell(installCmd)
            val output = resp.allOutput.trim()

            if (!com.revivelink.provisioning.CompanionProvisioner.isInstallSuccess(output, resp.exitCode)) {
                val errMsg = com.revivelink.provisioning.CompanionProvisioner.friendlyInstallError(output)
                AppLogBuffer.add(TAG, "Falha ao instalar APK: $errMsg", isError = true)
                return@withContext Result.failure(IllegalStateException(errMsg))
            }

            AppLogBuffer.add(TAG, "APK instalado com sucesso (${localApkFile.name})")
            Result.success("APK instalado com sucesso.")
        } catch (t: Throwable) {
            AppLogBuffer.add(TAG, "Erro ao instalar APK: ${t.message}", isError = true)
            Result.failure(t)
        } finally {
            try {
                currentDadb.shell("rm -f \"$remotePath\"")
            } catch (_: Throwable) {}
        }
    }

    /**
     * Configura o app complementar transparente (com.revivelink.host) após instalação via ADB autorizado:
     * concede WRITE_SECURE_SETTINGS, POST_NOTIFICATIONS (API 33+), exceção de bateria e inicia o serviço.
     */
    suspend fun configureCompanionHelper(
        onProgress: (String) -> Unit = {}
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        val currentDadb = dadb
            ?: return@withContext Result.failure(IllegalStateException("Dispositivo não conectado via ADB"))
        val pkg = com.revivelink.provisioning.CompanionProvisioner.COMPANION_PACKAGE
        val applied = mutableListOf<String>()

        try {
            val sdkInt = try {
                currentDadb.shell("getprop ro.build.version.sdk").allOutput.trim().toIntOrNull() ?: 30
            } catch (_: Throwable) {
                30
            }

            onProgress("Concedendo permissões do Helper (WRITE_SECURE_SETTINGS)…")
            val cmds = com.revivelink.provisioning.CompanionProvisioner.buildGrantCommands(pkg, sdkInt)
            for (cmd in cmds) {
                try {
                    val res = currentDadb.shell(cmd)
                    when {
                        cmd.contains("WRITE_SECURE_SETTINGS") -> {
                            if (res.exitCode == 0) {
                                applied.add("Permissão WRITE_SECURE_SETTINGS concedida (evita expiração em 7 dias e mantém Wi-Fi ADB).")
                            } else {
                                applied.add("Aviso: fabricante recusou WRITE_SECURE_SETTINGS (${res.allOutput.trim().take(80)}).")
                            }
                        }
                        cmd.contains("POST_NOTIFICATIONS") -> {
                            if (res.exitCode == 0) {
                                applied.add("Permissão de notificação concedida ao Helper.")
                            }
                        }
                        cmd.contains("deviceidle whitelist") -> {
                            if (res.exitCode == 0) {
                                applied.add("Helper adicionado à lista de exceções de economia de bateria.")
                            }
                        }
                    }
                } catch (t: Throwable) {
                    applied.add("Aviso ao executar ajuste: ${t.message}")
                }
            }

            onProgress("Iniciando serviço AdbStraker Helper…")
            val fgsRes = try {
                currentDadb.shell(
                    "am start-foreground-service -n ${com.revivelink.provisioning.CompanionProvisioner.COMPANION_SERVICE}"
                )
            } catch (_: Throwable) {
                null
            }

            if (fgsRes != null && fgsRes.exitCode == 0 && !fgsRes.allOutput.contains("Error", ignoreCase = true)) {
                applied.add("Serviço AdbStraker Helper iniciado (notificação visível no aparelho alvo).")
            } else {
                val actRes = currentDadb.shell(
                    "am start -n ${com.revivelink.provisioning.CompanionProvisioner.COMPANION_ACTIVITY}"
                )
                if (actRes.exitCode == 0) {
                    applied.add("AdbStraker Helper aberto para iniciar o serviço em primeiro plano.")
                } else {
                    applied.add("Aviso: abra o app 'AdbStraker Helper' uma vez no aparelho alvo para iniciar o serviço.")
                }
            }

            AppLogBuffer.add(TAG, "Configuração do Helper concluída (${applied.size} etapas)")
            Result.success(applied)
        } catch (t: Throwable) {
            AppLogBuffer.add(TAG, "Erro ao configurar Helper: ${t.message}", isError = true)
            Result.failure(t)
        }
    }

    // ---------------------------------------------------------------------------
    // Remote file management (used by the target File Manager screen)
    // ---------------------------------------------------------------------------

    suspend fun runShellCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
        if (!FileListParser.isSafePath(command)) {
            return@withContext Result.failure(IllegalArgumentException("Comando contém caracteres não permitidos."))
        }
        val currentDadb = dadb
            ?: return@withContext Result.failure(IllegalStateException("Dispositivo não conectado via ADB"))
        try {
            val response = currentDadb.shell(command)
            Result.success(response.allOutput)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun listRemoteDir(path: String): Result<List<FileListParser.FsEntry>> = withContext(Dispatchers.IO) {
        val clean = path.trim()
        if (!FileListParser.isSafePath(clean)) {
            return@withContext Result.failure(IllegalArgumentException("Caminho inválido: caracteres não permitidos."))
        }
        val currentDadb = dadb
            ?: return@withContext Result.failure(IllegalStateException("Dispositivo não conectado via ADB"))
        try {
            val response = currentDadb.shell("ls -lA \"$clean\" 2>/dev/null")
            if (response.exitCode != 0 && response.allOutput.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Não foi possível listar $clean"))
            }
            val entries = FileListParser.parse(response.allOutput)
            Result.success(entries)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun makeRemoteDir(path: String): Result<Unit> = withContext(Dispatchers.IO) {
        val clean = path.trim()
        if (!FileListParser.isSafePath(clean) || clean == "/") {
            return@withContext Result.failure(IllegalArgumentException("Caminho inválido para criar pasta."))
        }
        val currentDadb = dadb
            ?: return@withContext Result.failure(IllegalStateException("Dispositivo não conectado via ADB"))
        try {
            val response = currentDadb.shell("mkdir -p \"$clean\"")
            if (response.exitCode == 0) {
                AppLogBuffer.add(TAG, "Pasta criada no alvo: $clean")
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException(response.allOutput.ifBlank { "mkdir falhou" }))
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun removeRemotePath(path: String): Result<Unit> = withContext(Dispatchers.IO) {
        val clean = path.trim()
        val protectedRoots = listOf("/", "/data", "/data/local/tmp", "/sdcard", "/storage", "/system")
        if (!FileListParser.isSafePath(clean) || clean in protectedRoots || clean.contains("..")) {
            return@withContext Result.failure(IllegalArgumentException("Caminho protegido ou inválido."))
        }
        val currentDadb = dadb
            ?: return@withContext Result.failure(IllegalStateException("Dispositivo não conectado via ADB"))
        try {
            val response = currentDadb.shell("rm -rf \"$clean\"")
            if (response.exitCode == 0) {
                AppLogBuffer.add(TAG, "Removido no alvo: $clean")
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException(response.allOutput.ifBlank { "rm falhou" }))
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun pushLocalFile(localFile: File, remotePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        val clean = remotePath.trim()
        if (!FileListParser.isSafePath(clean) || clean.endsWith("/")) {
            return@withContext Result.failure(IllegalArgumentException("Caminho remoto inválido para envio."))
        }
        if (!localFile.exists() || localFile.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("Ficheiro local vazio ou inexistente."))
        }
        val currentDadb = dadb
            ?: return@withContext Result.failure(IllegalStateException("Dispositivo não conectado via ADB"))
        try {
            currentDadb.push(localFile, clean, 420, System.currentTimeMillis())
            AppLogBuffer.add(TAG, "Ficheiro enviado: ${localFile.name} → $clean")
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun pullRemoteFile(remotePath: String, localFile: File): Result<File> = withContext(Dispatchers.IO) {
        val clean = remotePath.trim()
        if (!FileListParser.isSafePath(clean) || clean.endsWith("/")) {
            return@withContext Result.failure(IllegalArgumentException("Caminho remoto inválido para download."))
        }
        val currentDadb = dadb
            ?: return@withContext Result.failure(IllegalStateException("Dispositivo não conectado via ADB"))
        try {
            localFile.parentFile?.mkdirs()
            currentDadb.pull(localFile, clean)
            if (!localFile.exists() || localFile.length() == 0L) {
                return@withContext Result.failure(IllegalStateException("Download veio vazio"))
            }
            AppLogBuffer.add(TAG, "Ficheiro baixado: $clean → ${localFile.name} (${localFile.length() / 1024} KB)")
            Result.success(localFile)
        } catch (t: Throwable) {
            try { localFile.delete() } catch (_: Exception) {}
            Result.failure(t)
        }
    }

    fun disconnect() {
        disconnectUnlocked()
    }

    private fun disconnectUnlocked() {
        try {
            shellStream?.close()
        } catch (_: Exception) {}
        shellStream = null

        try {
            dadb?.close()
        } catch (_: Exception) {}
        dadb = null
    }
}
