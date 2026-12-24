package com.revivelink

import com.revivelink.adb.ScrcpyServerCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * O server sai com "Unknown server option" se qualquer nome de parâmetro não
 * existir no jar embutido — estas opções já quebraram a conexão (v2.4.0 e
 * anteriores): codec_options (era video_codec_options) e o tunnel_forward=true
 * exigia adb reverse que o app nunca criava.
 */
class ScrcpyServerCommandTest {

    private val cmd = ScrcpyServerCommand.build(maxSize = 1280, bitRate = 8_000_000, maxFps = 30)

    private fun params(): List<String> =
        cmd.substringAfter("Server ").split(" ").filter { it.contains("=") }

    @Test
    fun serverListensOnAbstractSocket() {
        // tunnel_forward=false → server ESCUTA em localabstract:scrcpy (openSocket abre isso)
        assertTrue(params().contains("tunnel_forward=false"))
    }

    @Test
    fun codecOptionNameMatchesEmbeddedServer() {
        assertTrue(params().any { it.startsWith("video_codec_options=") })
        assertTrue("codec_options= cru não pode existir", params().none { it.startsWith("codec_options=") })
    }

    @Test
    fun noRiskyOrientationParam() {
        assertTrue(params().none { it.startsWith("capture_orientation") })
    }

    @Test
    fun coreParamsPresent() {
        assertTrue(params().any { it.startsWith("max_size=1280") })
        assertTrue(params().any { it.startsWith("video_bit_rate=8000000") })
        assertTrue(params().any { it.startsWith("max_fps=30") })
        assertTrue(params().contains("audio=false"))
        assertTrue(params().contains("control=true"))
        assertTrue(params().contains("send_frame_meta=true"))
        assertTrue(params().contains("stay_awake=true"))
    }

    @Test
    fun classpathAndEntryPoint() {
        assertTrue(cmd.startsWith("CLASSPATH=/data/local/tmp/adbstraker-scrcpy-server.jar"))
        assertTrue(cmd.contains("app_process / com.genymobile.scrcpy.Server ${ScrcpyServerCommand.DEFAULT_VERSION}"))
    }

    @Test
    fun knownOptionWhitelistOnly() {
        // Nomes aceitos pelo server embutido (confirmados no dex)
        val accepted = setOf(
            "audio", "control", "log_level", "max_fps", "max_size", "power_off_on_close",
            "send_frame_meta", "stay_awake", "tunnel_forward", "video_bit_rate",
            "video_codec_options", "capture_orientation"
        )
        val unknown = params().map { it.substringBefore("=") }.filter { it !in accepted }
        assertTrue("Opções desconhecidas: $unknown", unknown.isEmpty())
    }
}
