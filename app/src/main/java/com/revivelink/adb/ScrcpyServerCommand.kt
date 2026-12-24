package com.revivelink.adb

/**
 * Monta a linha de comando do scrcpy-server embutido (objeto puro, testável).
 *
 * IMPORTANTE: o server sai com "Unknown server option" se qualquer nome de
 * parâmetro não existir no jar embutido — opções válidas confirmadas no dex:
 * audio, control, log_level, max_fps, max_size, power_off_on_close,
 * send_frame_meta, stay_awake, tunnel_forward, video_bit_rate,
 * video_codec_options, capture_orientation.
 *
 * tunnel_forward=false faz o server ESCUTAR em localabstract:scrcpy — que é
 * exatamente o destino que o AdbManager.openSocket() abre via Dadb.open().
 * (Com tunnel_forward=true o server conecta para fora e exigiria `adb
 * reverse`, que este fluxo não cria.)
 */
object ScrcpyServerCommand {

    const val DEFAULT_VERSION = "4.1"

    fun build(
        version: String = DEFAULT_VERSION,
        maxSize: Int = 1280,
        bitRate: Int = 8_000_000,
        maxFps: Int = 30
    ): String {
        return "CLASSPATH=/data/local/tmp/adbstraker-scrcpy-server.jar " +
            "app_process / com.genymobile.scrcpy.Server $version " +
            "tunnel_forward=false audio=false control=true send_frame_meta=true " +
            "stay_awake=true max_size=$maxSize video_bit_rate=$bitRate max_fps=$maxFps " +
            "video_codec_options=i-frame-interval=1"
    }
}
