package com.revivelink.ui

import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.revivelink.adb.AdbManager
import com.revivelink.adb.FileListParser
import com.revivelink.data.AppLogBuffer
import com.revivelink.ui.theme.NeuAccentCoral
import com.revivelink.ui.theme.NeuBackground
import com.revivelink.ui.theme.NeuCyanLive
import com.revivelink.ui.theme.NeuSuccess
import com.revivelink.ui.theme.NeuSurfaceBright
import com.revivelink.ui.theme.NeuTextMuted
import com.revivelink.ui.theme.NeuTextPrimary
import com.revivelink.ui.theme.NeuTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Remote file manager over the authorized ADB session: browse the target
 * filesystem, send/receive files, create folders, delete entries and install
 * APKs — everything the user needs to operate a phone they cannot touch.
 */
@Composable
fun FileManagerScreen(
    adbManager: AdbManager,
    deviceName: String,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var currentPath by remember { mutableStateOf("/sdcard") }
    var entries by remember { mutableStateOf<List<FileListParser.FsEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var showMkdirDialog by remember { mutableStateOf(false) }
    var mkdirName by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf<FileListParser.FsEntry?>(null) }
    var installBusy by remember { mutableStateOf(false) }
    var pendingPushDir by remember { mutableStateOf<String?>(null) }
    var pendingInstallApk by remember { mutableStateOf<Boolean?>(null) }

    fun localDownloadsDir(): File {
        val ext = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        val dir = File(ext ?: File(context.filesDir, "downloads"), "AdbStraker")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun load(path: String) {
        if (!FileListParser.isSafePath(path)) {
            statusIsError = true
            statusMessage = "Caminho inválido"
            return
        }
        isLoading = true
        statusMessage = null
        coroutineScope.launch {
            val result = adbManager.listRemoteDir(path)
            isLoading = false
            result.onSuccess { list ->
                currentPath = path
                entries = list.sortedWith(
                    compareByDescending<FileListParser.FsEntry> { it.isDirectory }
                        .thenBy { it.name.lowercase(Locale.ROOT) }
                )
            }.onFailure { err ->
                statusIsError = true
                statusMessage = "Falha ao listar: ${err.message}"
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val dir = pendingPushDir
        pendingPushDir = null
        if (uri == null || dir == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            isLoading = true
            val result = withContext(Dispatchers.IO) {
                try {
                    val safeName = (uri.lastPathSegment ?: "ficheiro").takeLast(48).replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val tmp = File(context.cacheDir, "push_${System.currentTimeMillis()}_$safeName")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { output -> input.copyTo(output) }
                    } ?: throw IllegalStateException("Não foi possível ler o ficheiro selecionado")
                    val remote = "$dir/${tmp.name}"
                    adbManager.pushLocalFile(tmp, remote).map { remote }
                } catch (t: Throwable) {
                    Result.failure<String>(t)
                }
            }
            isLoading = false
            result.onSuccess { remote ->
                statusIsError = false
                statusMessage = "Enviado: ${remote.substringAfterLast('/')}"
            }.onFailure { err ->
                statusIsError = true
                statusMessage = "Falha ao enviar: ${err.message}"
            }
            load(dir)
        }
    }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        installBusy = true
        statusMessage = "Enviando e instalando APK…"
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val tmp = File(context.cacheDir, "install_${System.currentTimeMillis()}.apk")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { output -> input.copyTo(output) }
                    } ?: throw IllegalStateException("Não foi possível ler o APK selecionado")
                    adbManager.installApk(tmp)
                } catch (t: Throwable) {
                    com.revivelink.provisioning.CompanionProvisioner.friendlyInstallError(t.message.orEmpty())
                        .let { Result.failure<String>(IllegalStateException(it)) }
                }
            }
            installBusy = false
            result.onSuccess { msg ->
                statusIsError = false
                statusMessage = msg
                Toast.makeText(context, "APK instalado no alvo", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                statusIsError = true
                statusMessage = "Falha ao instalar: ${err.message}"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NeuBackground)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NeumorphicIconButton(
                    onClick = onClose,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Voltar",
                    visualSize = 38.dp,
                    iconSize = 18.dp,
                    cornerRadius = 11.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Ficheiros do Alvo",
                        color = NeuTextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = deviceName.ifBlank { "dispositivo conectado" },
                        color = NeuTextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NeumorphicIconButton(
                    onClick = { showMkdirDialog = true },
                    icon = Icons.Default.Add,
                    contentDescription = "Nova pasta",
                    tint = NeuSuccess,
                    visualSize = 36.dp,
                    iconSize = 18.dp,
                    cornerRadius = 10.dp
                )
                NeumorphicIconButton(
                    onClick = {
                        pendingPushDir = currentPath
                        filePicker.launch(arrayOf("*/*"))
                    },
                    icon = Icons.Default.FileUpload,
                    contentDescription = "Enviar ficheiro para o alvo",
                    tint = NeuCyanLive,
                    visualSize = 36.dp,
                    iconSize = 18.dp,
                    cornerRadius = 10.dp
                )
                NeumorphicIconButton(
                    onClick = { pendingInstallApk = true; apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                    icon = Icons.Default.InstallMobile,
                    contentDescription = "Instalar APK no alvo",
                    tint = NeuAccentCoral,
                    visualSize = 36.dp,
                    iconSize = 18.dp,
                    cornerRadius = 10.dp
                )
                NeumorphicIconButton(
                    onClick = { load(currentPath) },
                    icon = Icons.Default.Refresh,
                    contentDescription = "Atualizar",
                    visualSize = 36.dp,
                    iconSize = 18.dp,
                    cornerRadius = 10.dp
                )
            }
        }

        NeumorphicCard(
            cornerRadius = 14.dp,
            shadowOffset = 2.dp,
            shadowBlur = 5.dp,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = currentPath,
                color = NeuTextSecondary,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        statusMessage?.let { msg ->
            Text(
                text = msg,
                color = if (statusIsError) NeuAccentCoral else NeuSuccess,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (installBusy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = NeuAccentCoral, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Instalando APK no alvo…", color = NeuTextSecondary, fontSize = 12.sp)
            }
        }

        NeumorphicCard(
            cornerRadius = 16.dp,
            shadowOffset = 3.dp,
            shadowBlur = 6.dp,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (isLoading && entries.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = NeuAccentCoral, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    if (currentPath != "/") {
                        item {
                            FileEntryRow(
                                name = "..",
                                isDirectory = true,
                                sizeText = "",
                                tint = NeuTextMuted,
                                onClick = {
                                    val parent = currentPath.trimEnd('/').substringBeforeLast('/', missingDelimiterValue = "/")
                                    load(parent.ifBlank { "/" })
                                }
                            )
                        }
                    }
                    items(entries, key = { it.name + it.isDirectory.toString() }) { entry ->
                        FileEntryRow(
                            name = entry.name,
                            isDirectory = entry.isDirectory,
                            sizeText = if (entry.isDirectory) "" else formatSize(entry.sizeBytes),
                            tint = if (entry.isDirectory) NeuCyanLive else NeuTextPrimary,
                            onClick = {
                                val child = if (currentPath.endsWith("/")) "$currentPath${entry.name}" else "$currentPath/${entry.name}"
                                if (entry.isDirectory) {
                                    load(child)
                                } else {
                                    confirmRemove = entry
                                }
                            }
                        )
                    }
                    if (entries.isEmpty() && !isLoading) {
                        item {
                            Text(
                                text = "Pasta vazia",
                                color = NeuTextMuted,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showMkdirDialog) {
        AlertDialog(
            onDismissRequest = { showMkdirDialog = false },
            containerColor = NeuSurfaceBright,
            titleContentColor = NeuTextPrimary,
            textContentColor = NeuTextSecondary,
            title = { Text("Nova pasta no alvo", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold) },
            text = {
                Column {
                    Text("Criada dentro de $currentPath", fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    NeumorphicTextField(
                        value = mkdirName,
                        onValueChange = { mkdirName = it.filterNot { ch -> ch in ";|&`\"'\n" } },
                        placeholder = "nome-da-pasta",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showMkdirDialog = false
                    val name = mkdirName.trim()
                    if (name.isNotBlank()) {
                        coroutineScope.launch {
                            val child = if (currentPath.endsWith("/")) "$currentPath$name" else "$currentPath/$name"
                            adbManager.makeRemoteDir(child).onSuccess {
                                mkdirName = ""
                                statusIsError = false
                                statusMessage = "Pasta criada: $name"
                                load(currentPath)
                            }.onFailure { err ->
                                statusIsError = true
                                statusMessage = "Falha ao criar pasta: ${err.message}"
                            }
                        }
                    }
                }) { Text("Criar", color = NeuAccentCoral, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showMkdirDialog = false }) { Text("Cancelar", color = NeuTextSecondary) }
            }
        )
    }

    confirmRemove?.let { entry ->
        val child = if (currentPath.endsWith("/")) "$currentPath${entry.name}" else "$currentPath/${entry.name}"
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            containerColor = NeuSurfaceBright,
            titleContentColor = NeuTextPrimary,
            textContentColor = NeuTextSecondary,
            title = { Text(entry.name, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Text(
                    text = buildString {
                        append(if (entry.isDirectory) "Pasta " else "Ficheiro ")
                        append("no alvo: $child")
                        if (!entry.isDirectory) append(" · ${formatSize(entry.sizeBytes)}")
                    },
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    coroutineScope.launch {
                        adbManager.removeRemotePath(child).onSuccess {
                            statusIsError = false
                            statusMessage = "Removido: ${entry.name}"
                            load(currentPath)
                        }.onFailure { err ->
                            statusIsError = true
                            statusMessage = "Falha ao remover: ${err.message}"
                        }
                    }
                }) { Text("Remover", color = NeuAccentCoral, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                Row {
                    if (!entry.isDirectory) {
                        TextButton(onClick = {
                            confirmRemove = null
                            coroutineScope.launch {
                                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                                val dest = File(localDownloadsDir(), "alvo_${entry.name.take(40)}_$stamp")
                                val res = adbManager.pullRemoteFile(child, dest)
                                res.onSuccess { f ->
                                    statusIsError = false
                                    statusMessage = "Baixado: ${f.name} (${formatSize(f.length())})"
                                    AppLogBuffer.add("FileManager", "Download do alvo concluído: ${f.name}")
                                }.onFailure { err ->
                                    statusIsError = true
                                    statusMessage = "Falha ao baixar: ${err.message}"
                                }
                            }
                        }) { Text("Baixar", color = NeuCyanLive, fontWeight = FontWeight.Bold) }
                        if (entry.name.endsWith(".apk", ignoreCase = true)) {
                            TextButton(onClick = {
                                confirmRemove = null
                                installBusy = true
                                coroutineScope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        val tmp = File(context.cacheDir, "inst_${System.currentTimeMillis()}.apk")
                                        adbManager.pullRemoteFile(child, tmp).map { tmp }
                                    }
                                    val final = res.mapCatching { f ->
                                        adbManager.installApk(f).getOrThrow()
                                    }
                                    installBusy = false
                                    final.onSuccess {
                                        statusIsError = false
                                        statusMessage = "APK instalado: ${entry.name}"
                                        tmpCleanup(res.getOrNull())
                                    }.onFailure { err ->
                                        statusIsError = true
                                        statusMessage = "Falha ao instalar: ${err.message}"
                                    }
                                }
                            }) { Text("Instalar", color = NeuSuccess, fontWeight = FontWeight.Bold) }
                        }
                    }
                    TextButton(onClick = { confirmRemove = null }) { Text("Fechar", color = NeuTextSecondary) }
                }
            }
        )
    }
}

private fun tmpCleanup(file: File?) {
    try { file?.delete() } catch (_: Exception) {}
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024L -> String.format(Locale.getDefault(), "%.1f KB", bytes / 1024f)
    else -> "$bytes B"
}

@Composable
private fun FileEntryRow(
    name: String,
    isDirectory: Boolean,
    sizeText: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = when {
                name == ".." -> Icons.Default.FolderOpen
                isDirectory -> Icons.Default.Folder
                name.endsWith(".apk", ignoreCase = true) -> Icons.Default.InstallMobile
                name.endsWith(".txt", ignoreCase = true) || name.endsWith(".log", ignoreCase = true) -> Icons.Default.Description
                else -> Icons.Default.InsertDriveFile
            },
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = name,
            color = NeuTextPrimary,
            fontSize = 12.5.sp,
            fontWeight = if (isDirectory) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (sizeText.isNotBlank()) {
            Text(
                text = sizeText,
                color = NeuTextMuted,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
