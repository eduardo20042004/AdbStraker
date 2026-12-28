package com.revivelink.control

import android.util.Log
import dadb.AdbStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.DataInputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean

class ScrcpyController(
    private val controlStream: AdbStream,
    private val coroutineScope: CoroutineScope
) {
    companion object {
        private const val TAG = "ScrcpyController"
        private const val MAX_QUEUED_MOVE_EVENTS = 24
    }

    private val outputStream: OutputStream = controlStream.sink.outputStream()
    private val inputStream = controlStream.source.inputStream()

    // Guaranteed lane for taps, ups, keycodes, clipboard, and reset commands
    private val reliableChannel = Channel<ByteArray>(capacity = Channel.UNLIMITED)

    // Bounded drop-oldest lane for high-frequency ACTION_MOVE events so latency never builds up
    private val moveChannel = Channel<ByteArray>(
        capacity = MAX_QUEUED_MOVE_EVENTS,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
    )

    private val isClosed = AtomicBoolean(false)
    private var sendJob: Job? = null
    private var moveSendJob: Job? = null
    private var receiveJob: Job? = null
    private val writeLock = Any()

    var onClipboardReceived: ((String) -> Unit)? = null

    init {
        sendJob = coroutineScope.launch(Dispatchers.IO) {
            try {
                for (data in reliableChannel) {
                    if (!isActive || isClosed.get()) break
                    writePacket(data)
                }
            } catch (e: Exception) {
                Log.d(TAG, "Control send loop ended: ${e.message}")
            }
        }

        moveSendJob = coroutineScope.launch(Dispatchers.IO) {
            try {
                for (data in moveChannel) {
                    if (!isActive || isClosed.get()) break
                    writePacket(data)
                }
            } catch (e: Exception) {
                Log.d(TAG, "Move send loop ended: ${e.message}")
            }
        }

        receiveJob = coroutineScope.launch(Dispatchers.IO) {
            val dis = DataInputStream(inputStream)
            try {
                while (isActive && !isClosed.get()) {
                    val type = dis.readByte().toInt()
                    when (type) {
                        0 -> { // TYPE_CLIPBOARD
                            val len = dis.readInt()
                            if (len in 0..1_048_576) {
                                val textBytes = ByteArray(len)
                                dis.readFully(textBytes)
                                val text = String(textBytes, Charsets.UTF_8)
                                onClipboardReceived?.invoke(text)
                            }
                        }
                        1 -> { // TYPE_ACK_CLIPBOARD
                            dis.readLong()
                        }
                        2 -> { // TYPE_UHID_OUTPUT
                            dis.readShort()
                            val len = dis.readShort().toInt() and 0xFFFF
                            var remaining = len
                            while (remaining > 0) {
                                val skipped = dis.skipBytes(remaining)
                                if (skipped <= 0) break
                                remaining -= skipped
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "Control read loop ended: ${e.message}")
            }
        }
    }

    private fun writePacket(data: ByteArray) {
        synchronized(writeLock) {
            if (isClosed.get()) return
            outputStream.write(data)
            outputStream.flush()
        }
    }

    fun sendRaw(data: ByteArray) {
        if (!isClosed.get()) {
            reliableChannel.trySend(data)
        }
    }

    fun sendTouchEvent(
        action: Int,
        pointerId: Long,
        x: Int,
        y: Int,
        screenWidth: Int,
        screenHeight: Int,
        pressure: Float = 1.0f
    ) {
        if (isClosed.get()) return
        val bytes = ControlMessage.createTouchEvent(
            action = action,
            pointerId = pointerId,
            x = x,
            y = y,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            pressure = pressure
        )
        if (action == ControlMessage.ACTION_MOVE) {
            moveChannel.trySend(bytes)
        } else {
            reliableChannel.trySend(bytes)
        }
    }

    fun pressKey(keycode: Int) {
        if (isClosed.get()) return
        val down = ControlMessage.createKeycodeEvent(ControlMessage.ACTION_DOWN, keycode)
        val up = ControlMessage.createKeycodeEvent(ControlMessage.ACTION_UP, keycode)
        sendRaw(down)
        coroutineScope.launch(Dispatchers.IO) {
            delay(45)
            sendRaw(up)
        }
    }

    fun sendBack() {
        if (isClosed.get()) return
        val down = ControlMessage.createBackOrScreenOnEvent(ControlMessage.ACTION_DOWN)
        val up = ControlMessage.createBackOrScreenOnEvent(ControlMessage.ACTION_UP)
        sendRaw(down)
        coroutineScope.launch(Dispatchers.IO) {
            delay(45)
            sendRaw(up)
        }
    }

    fun sendHome() = pressKey(ControlMessage.KEYCODE_HOME)
    fun sendRecents() = pressKey(ControlMessage.KEYCODE_APP_SWITCH)
    fun sendPower() = pressKey(ControlMessage.KEYCODE_POWER)
    fun sendVolumeUp() = pressKey(ControlMessage.KEYCODE_VOLUME_UP)
    fun sendVolumeDown() = pressKey(ControlMessage.KEYCODE_VOLUME_DOWN)
    fun sendWakeUp() = pressKey(ControlMessage.KEYCODE_WAKEUP)

    fun setScreenPowerMode(on: Boolean) {
        sendRaw(ControlMessage.createSetDisplayPower(on))
    }

    fun sendScreenOff() = setScreenPowerMode(false)
    fun sendScreenOn() = setScreenPowerMode(true)

    fun resetVideo() {
        sendRaw(ControlMessage.createResetVideo())
    }

    fun expandNotificationPanel() {
        sendRaw(ControlMessage.createExpandNotificationPanel())
    }

    fun expandSettingsPanel() {
        sendRaw(ControlMessage.createExpandSettingsPanel())
    }

    fun collapsePanels() {
        sendRaw(ControlMessage.createCollapsePanels())
    }

    fun setClipboard(text: String, paste: Boolean = false) {
        sendRaw(ControlMessage.createSetClipboardEvent(text, paste))
    }

    /** Envia texto literal (scrcpy TYPE_INJECT_TEXT) — usado pelo PIN se o
     *  ecrã de bloqueio aceitar entrada de texto. */
    fun sendText(text: String) {
        sendRaw(ControlMessage.createTextEvent(text))
    }

    /** Swipe sintético em coordenadas do VÍDEO (espaço do dispositivo alvo). */
    fun sendSwipe(
        x1: Int, y1: Int, x2: Int, y2: Int,
        screenWidth: Int, screenHeight: Int,
        steps: Int = 12, stepDelayMs: Long = 16
    ) {
        if (isClosed.get()) return
        val pointer = 7L // ponteiro virtual dedicado aos gestos automáticos
        sendTouchEvent(ControlMessage.ACTION_DOWN, pointer, x1, y1, screenWidth, screenHeight)
        coroutineScope.launch(Dispatchers.IO) {
            repeat(steps) { i ->
                delay(stepDelayMs)
                val t = (i + 1).toFloat() / (steps + 1)
                val x = (x1 + (x2 - x1) * t).toInt()
                val y = (y1 + (y2 - y1) * t).toInt()
                sendTouchEvent(ControlMessage.ACTION_MOVE, pointer, x, y, screenWidth, screenHeight)
            }
            delay(stepDelayMs)
            sendTouchEvent(ControlMessage.ACTION_UP, pointer, x2, y2, screenWidth, screenHeight)
        }
    }

    /**
     * Desbloqueio automático: acorda (WAKEUP), dispensa o keyguard (MENU),
     * faz o swipe para cima e digita o PIN por keycodes numéricos + ENTER.
     * Cada etapa espera um pouco — o keyguard demora a aceitar eventos.
     */
    fun sendUnlockSequence(pin: String?, screenWidth: Int, screenHeight: Int) {
        if (isClosed.get()) return
        sendWakeUp()
        coroutineScope.launch(Dispatchers.IO) {
            try {
                delay(350)
                sendRaw(ControlMessage.createBackOrScreenOnEvent(ControlMessage.ACTION_DOWN))
                delay(60)
                sendRaw(ControlMessage.createBackOrScreenOnEvent(ControlMessage.ACTION_UP))
                delay(500)
                // swipe para cima (deslize de desbloqueio), centro-baixo → centro-meio
                val cx = screenWidth / 2
                sendSwipe(cx, (screenHeight * 0.78f).toInt(), cx, (screenHeight * 0.35f).toInt(),
                    screenWidth, screenHeight)
                delay(700)
                if (!pin.isNullOrBlank()) {
                    for (c in pin) {
                        val kc = ControlMessage.keycodeForDigit(c) ?: continue
                        pressKey(kc)
                        delay(120)
                    }
                    delay(150)
                    pressKey(ControlMessage.KEYCODE_ENTER)
                }
            } catch (_: Throwable) {}
        }
    }

    /** Bloqueio: desliga o visor (SET_SCREEN_POWER_MODE off) + tecla POWER. */
    fun sendLockSequence() {
        if (isClosed.get()) return
        setScreenPowerMode(false)
        coroutineScope.launch(Dispatchers.IO) {
            delay(120)
            try { sendPower() } catch (_: Throwable) {}
        }
    }

    fun close() {
        if (!isClosed.compareAndSet(false, true)) return
        reliableChannel.close()
        moveChannel.close()
        sendJob?.cancel()
        moveSendJob?.cancel()
        receiveJob?.cancel()
        sendJob = null
        moveSendJob = null
        receiveJob = null
        onClipboardReceived = null
    }
}
