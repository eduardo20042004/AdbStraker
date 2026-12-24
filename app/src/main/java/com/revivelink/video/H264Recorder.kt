package com.revivelink.video

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Client-side H.264/H.265 recorder: muxes the raw scrcpy video stream packets
 * (config packet + samples) into an MP4 file on the CONTROLLER device.
 *
 * This replaces the old `screenrecord` shell approach which blocked on the ADB
 * shell read-timeout (15 s) and killed the whole multiplexed ADB connection
 * ("Falha ao gravar/baixar: null" followed by "Broken pipe").
 *
 * Thread-safety: [writeConfig] and [writeSample] are called from the video
 * feeder loop (single thread). start/stop are called from coroutines but
 * guarded by [started]/[closed] flags and an internal lock.
 */
class H264Recorder(
    val outputFile: File,
    private val mimeType: String,
    private val width: Int,
    private val height: Int
) {
    companion object {
        private const val TAG = "H264Recorder"
    }

    private val lock = Any()
    private val started = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private var muxer: MediaMuxer? = null
    private var trackIndex = -1
    private var firstPtsUs: Long = -1L
    private var samplesWritten = 0
    private var framesDroppedBeforeStart = 0

    val isCapturing: Boolean get() = started.get() && !closed.get()

    /**
     * Registers the track with the codec config packet (SPS/PPS for AVC,
     * VPS/SPS/PPS for HEVC) and starts the muxer. Must be called before
     * the first [writeSample].
     */
    fun start(configData: ByteArray) {
        synchronized(lock) {
            if (started.get() || closed.get()) return
            try {
                val format = MediaFormat.createVideoFormat(mimeType, width, height).apply {
                    setByteBuffer("csd-0", ByteBuffer.wrap(configData))
                }
                val newMuxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                trackIndex = newMuxer.addTrack(format)
                newMuxer.start()
                muxer = newMuxer
                firstPtsUs = -1L
                started.set(true)
                Log.d(TAG, "Recording started: ${outputFile.name} ($mimeType ${width}x${height})")
            } catch (t: Throwable) {
                closed.set(true)
                try { muxer?.release() } catch (_: Exception) {}
                muxer = null
                throw IllegalStateException("Falha ao iniciar gravação: ${t.message}", t)
            }
        }
    }

    fun writeConfig(configData: ByteArray) {
        // Only meaningful before the muxer starts; afterwards config packets
        // are already encoded in csd-0 and must not be written as samples.
        synchronized(lock) {
            if (!started.get() || closed.get()) return
        }
    }

    /** Writes one video sample (access unit). Keyframes flagged for MP4 sync samples. */
    fun writeSample(data: ByteArray, size: Int, ptsUs: Long, isKeyFrame: Boolean) {
        synchronized(lock) {
            if (!started.get() || closed.get()) {
                framesDroppedBeforeStart++
                return
            }
            if (firstPtsUs < 0L) {
                firstPtsUs = ptsUs
            }
            val relPts = (ptsUs - firstPtsUs).coerceAtLeast(0L)
            try {
                val info = MediaCodec.BufferInfo().apply {
                    set(0, size, relPts, if (isKeyFrame) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                }
                muxer!!.writeSampleData(trackIndex, ByteBuffer.wrap(data, 0, size), info)
                samplesWritten++
            } catch (t: Throwable) {
                Log.w(TAG, "writeSampleData failed: ${t.message}")
            }
        }
    }

    /** Finalizes the MP4. Safe to call multiple times. Returns true when samples were written. */
    fun stop(): Boolean {
        synchronized(lock) {
            if (closed.getAndSet(true)) {
                return samplesWritten > 0
            }
            try {
                if (started.get()) {
                    muxer?.stop()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "muxer.stop failed (samples=$samplesWritten): ${t.message}")
            } finally {
                try { muxer?.release() } catch (_: Exception) {}
                muxer = null
            }
            Log.d(TAG, "Recording stopped: ${outputFile.name}, samples=$samplesWritten")
            return samplesWritten > 0
        }
    }

    /** True when stop() produced a usable MP4 file. */
    fun finalizeAndValidate(): Boolean {
        stop()
        return outputFile.exists() && outputFile.length() > 4096L
    }
}
