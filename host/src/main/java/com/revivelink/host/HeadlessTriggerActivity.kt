package com.revivelink.host

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Tela de status do Helper — ícone do lançador. Ao abrir:
 *  1. pede a permissão de notificações (Android 13+),
 *  2. inicia (ou confirma) o serviço em primeiro plano,
 *  3. mostra em tempo real: conexão ao relé VPS, ID do aparelho e estado
 *     da porta ADB 5555 — sem «instalou e nada acontece».
 *
 * O Helper funciona SEM permissões especiais para se conectar ao relé
 * (só INTERNET); WRITE_SECURE_SETTINGS é opcional (mantém a depuração
 * viva — concedida via ADB pelo app controlador).
 */
class HeadlessTriggerActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var statusView: TextView
    private lateinit var adbView: TextView
    private lateinit var idView: TextView
    private lateinit var permView: TextView

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1200)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0B1220")) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(col)

        fun title(text: String) = TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        }

        fun label(text: String) = TextView(this).apply {
            this.text = text
            setTextColor(Color.parseColor("#9FB3C8"))
            textSize = 13f
            setPadding(0, pad / 2, 0, 0)
        }

        col.addView(title("AdbStraker Helper"))
        col.addView(TextView(this).apply {
            text = "Ponte do aparelho para o acesso à distância (VPS)."
            setTextColor(Color.parseColor("#9FB3C8"))
            textSize = 12f
            setPadding(0, 8, 0, 0)
        })

        permView = label("—")
        col.addView(permView)

        col.addView(label("Relé VPS:"))
        statusView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
        }
        col.addView(statusView)

        col.addView(label("ID do aparelho (ANDROID_ID):"))
        idView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
        }
        col.addView(idView)

        col.addView(label("Porta ADB 5555 (necessária para o espelhamento à distância):"))
        adbView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
        }
        col.addView(adbView)

        col.addView(Button(this).apply {
            text = "INICIAR / REINICIAR SERVIÇO"
            setOnClickListener {
                try {
                    HostService.start(this@HeadlessTriggerActivity)
                    Toast.makeText(context, "Serviço iniciado", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "Erro: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        })

        col.addView(TextView(this).apply {
            text = "A porta 5555 é limpa quando o aparelho reinicia. Reative uma vez " +
                "pelo app AdbStraker (USB/Wi-Fi, switch «Ativar porta 5555») ou por um PC com adb."
            setTextColor(Color.parseColor("#9FB3C8"))
            textSize = 11f
            setPadding(0, pad, 0, 0)
        })

        setContentView(root)

        requestNotificationPermissionIfNeeded()
        HostService.start(this)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            try {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 42)
            } catch (_: Throwable) {}
        }
    }

    private fun refresh() {
        val st = RelayClient.status.value
        statusView.text = when (st) {
            "conectado ao relé", "controlador pareado" -> "● CONECTADO ($st)"
            else -> "○ $st"
        }
        statusView.setTextColor(
            if (st.startsWith("conectado")) Color.parseColor("#22C55E") else Color.parseColor("#F59E0B")
        )
        idView.text = RelayClient.deviceIdShown.value.ifBlank { "…" }
        when (RelayClient.adbPort5555.value) {
            true -> {
                adbView.text = "● ATIVA — pronto para espelhar"
                adbView.setTextColor(Color.parseColor("#22C55E"))
            }
            false -> {
                adbView.text = "○ INATIVA — reative via USB/Wi-Fi (porta 5555)"
                adbView.setTextColor(Color.parseColor("#F59E0B"))
            }
            null -> {
                adbView.text = "… verificando"
                adbView.setTextColor(Color.parseColor("#9FB3C8"))
            }
        }
        permView.text = if (AdbAutoGuard.hasWriteSecureSettings(this)) {
            "✓ WRITE_SECURE_SETTINGS concedida (manutenção automática ativa)"
        } else {
            "Sem WRITE_SECURE_SETTINGS — opcional; conceda via app controlador (USB/Wi-Fi) para manter a depuração sempre viva"
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
    }
}
