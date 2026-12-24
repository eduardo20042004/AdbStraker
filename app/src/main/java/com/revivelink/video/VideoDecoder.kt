package com.revivelink.video

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import dadb.AdbStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.DataInputStream
import java.nio.ByteBuffer

class VideoDecoder(
    private val videoStream: AdbStream,
    private var surface: Surface,
    private val coroutineScope: CoroutineScope,
    private val onConfigured: (deviceName: String, width: Int, height: Int) -> Unit,
    private val onDimensionChanged: (width: Int, height: Int) -> Unit = { _, _ -> },
    private val onFpsUpdate: (fps: Int) -> Unit,
    private val onError: (Throwable) -> Unit,
    private val onStatsUpdate: (fps: Int, droppedFrames: Int) -> Unit = { _, _ -> }
) {
    companion object {
        private const val TAG = "VideoDecoder"
        private const val FLAG_SESSION: Long = 1L shl 63     // 0x8000000000000000L
        private const val FLAG_CONFIG: Long = 1L shl 62      // 0x4000000000000000L
        private const val FLAG_KEY_FRAME: Long = 1L shl 61   // 0x2000000000000000L
        private const val PTS_MASK: Long = 0x1FFFFFFFFFFFFFFFL // bits 0..60
    }

    private val codecLock = Any()
    private var feederJob: Job? = null
    private var renderJob: Job? = null
    private var mediaCodec: MediaCodec? = null

    @Volatile
    private var isRunning = false

    @Volatile
    private var hasValidSurface = true

    @Volatile
    private var cachedFormat: MediaFormat? = null

    @Volatile
    private var cachedMimeType: String? = null

    @Volatile
    private var cachedConfigData: ByteArray? = null

    private var maxDim: Int = 2560
    private var hasReceivedInitialConfig = false

    /**
     * Optional sink invoked for every raw stream packet (config + samples)
     * used by the client-side H264Recorder. The sink receives a COPY of the
     * packet bytes (the feeder buffer is reused). Null by default = zero cost.
     */
    @Volatile
    var rawPacketSink: ((data: ByteArray, size: Int, isConfig: Boolean, isKeyFrame: Boolean, ptsUs: Long) -> Unit)? = null

    val currentMimeType: String?
        get() = cachedMimeType

    fun start() {
        if (isRunning) return
        isRunning = true

        feederJob = coroutineScope.launch(Dispatchers.IO) {
            try {
                runDecodePipeline()
            } catch (t: Throwable) {
                if (isRunning && isActive) {
                    val msg = t.message ?: ""
                    if (!msg.contains("Released", ignoreCase = true) && !msg.contains("closed", ignoreCase = true)) {
                        Log.e(TAG, "Video decoding feeder error", t)
                        onError(t)
                    }
                }
            } finally {
                stopInternal()
            }
        }
    }

    private fun applyLowLatencyHints(format: MediaFormat, maxDimension: Int) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
            }
        } catch (_: Exception) {}
        try {
            // Priority 0 = realtime decoding
            format.setInteger(MediaFormat.KEY_PRIORITY, 0)
        } catch (_: Exception) {}
        try {
            format.setInteger(MediaFormat.KEY_OPERATING_RATE, 60)
        } catch (_: Exception) {}
        try {
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1024 * 1024)
        } catch (_: Exception) {}
        try {
            format.setInteger(MediaFormat.KEY_MAX_WIDTH, maxDimension)
            format.setInteger(MediaFormat.KEY_MAX_HEIGHT, maxDimension)
        } catch (_: Exception) {}
    }

    private suspend fun CoroutineScope.runDecodePipeline() {
        val dis = DataInputStream(videoStream.source.inputStream().buffered(64 * 1024))

        // 1. Read dummy byte
        val dummy = dis.readByte()
        Log.d(TAG, "Read dummy byte: 0x%02X".format(dummy))

        // 2. Read 64 bytes device name
        val deviceNameBytes = ByteArray(64)
        dis.readFully(deviceNameBytes)
        val deviceName = String(deviceNameBytes, Charsets.UTF_8).trimEnd { it == '\u0000' }
        Log.d(TAG, "Target device name: $deviceName")

        // 3. Read Codec ID (4 bytes)
        val codecId = dis.readInt()

        // 4. Session metadata (width & height)
        val metaHeader = dis.readInt()
        val rawWidth: Int
        val rawHeight: Int
        if ((metaHeader and 0x80000000.toInt()) != 0) {
            rawWidth = dis.readInt()
            rawHeight = dis.readInt()
        } else {
            rawWidth = metaHeader
            rawHeight = dis.readInt()
        }

        val width = if (rawWidth > 0) rawWidth else 1280
        val height = if (rawHeight > 0) rawHeight else 720
        Log.d(TAG, "Video stream: codecId=0x%08X, width=$width, height=$height".format(codecId))

        onConfigured(deviceName, width, height)

        // 5. Initialize MediaCodec with low-latency & realtime hints
        val mimeType = if (codecId == 0x68323635) { // 'h265'
            MediaFormat.MIMETYPE_VIDEO_HEVC
        } else {
            MediaFormat.MIMETYPE_VIDEO_AVC // 'h264'
        }

        maxDim = maxOf(width, height, 2560)
        val format = MediaFormat.createVideoFormat(mimeType, width, height).apply {
            applyLowLatencyHints(this, maxDim)
        }

        cachedMimeType = mimeType
        cachedFormat = format
        hasReceivedInitialConfig = false

        synchronized(codecLock) {
            val codec = MediaCodec.createDecoderByType(mimeType)
            mediaCodec = codec
            codec.configure(format, surface, null, 0)
            codec.start()
        }

        // 6. Low-latency output drain loop (immediately renders latest frame & drops stale backlog)
        renderJob = launch(Dispatchers.IO) {
            val bufferInfo = MediaCodec.BufferInfo()
            var frameCount = 0
            var droppedCount = 0
            var lastFpsTime = SystemClock.elapsedRealtime()

            while (isRunning && isActive) {
                try {
                    val codec = synchronized(codecLock) { mediaCodec }
                    if (codec == null) {
                        delay(16)
                        continue
                    }

                    // Drain first available output buffer
                    var outIndex = codec.dequeueOutputBuffer(bufferInfo, 8_000)
                    if (outIndex >= 0) {
                        // Look ahead non-blocking: if newer frames are already decoded, drop older frames for minimal latency
                        var latestIndex = outIndex
                        var peekAttempts = 0
                        while (peekAttempts < 4) {
                            val nextIndex = try {
                                codec.dequeueOutputBuffer(bufferInfo, 0)
                            } catch (_: Exception) {
                                MediaCodec.INFO_TRY_AGAIN_LATER
                            }
                            if (nextIndex >= 0) {
                                try {
                                    codec.releaseOutputBuffer(latestIndex, false)
                                    droppedCount++
                                } catch (_: Exception) {}
                                latestIndex = nextIndex
                                peekAttempts++
                            } else {
                                if (nextIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                                    handleFormatChanged(codec)
                                }
                                break
                            }
                        }

                        val canRender = hasValidSurface && surface.isValid
                        try {
                            codec.releaseOutputBuffer(latestIndex, canRender)
                            if (canRender) frameCount++
                        } catch (_: Exception) {
                            try {
                                codec.releaseOutputBuffer(latestIndex, false)
                            } catch (_: Exception) {}
                        }

                        val now = SystemClock.elapsedRealtime()
                        if (now - lastFpsTime >= 1000) {
                            val fps = (frameCount * 1000f / (now - lastFpsTime)).toInt()
                            onFpsUpdate(fps)
                            onStatsUpdate(fps, droppedCount)
                            frameCount = 0
                            droppedCount = 0
                            lastFpsTime = now
                        }
                    } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        handleFormatChanged(codec)
                    }
                } catch (e: IllegalStateException) {
                    if (!isRunning || !isActive) break
                    delay(12)
                } catch (e: Exception) {
                    if (!isRunning || !isActive) break
                    delay(12)
                }
            }
        }

        // 7. Packet reading loop (Feeder)
        var packetData = ByteArray(128 * 1024)
        while (isRunning && isActive) {
            try {
                val ptsAndFlags = dis.readLong()

                // Handle dynamic SessionMeta packet injected during server reset (e.g., rotation)
                if ((ptsAndFlags and FLAG_SESSION) != 0L) {
                    val newWidth = ptsAndFlags.toInt()
                    val newHeight = dis.readInt()
                    Log.i(TAG, "Dynamic session reset detected! New size: ${newWidth}x${newHeight}")
                    onDimensionChanged(newWidth, newHeight)
                    continue
                }

                val packetSize = dis.readInt()
                if (packetSize <= 0 || packetSize > 5 * 1024 * 1024) {
                    Log.w(TAG, "Invalid packet size: $packetSize, terminating video loop")
                    break
                }

                if (packetData.size < packetSize) {
                    packetData = ByteArray(packetSize)
                }
                dis.readFully(packetData, 0, packetSize)

                val isConfig = (ptsAndFlags and FLAG_CONFIG) != 0L
                val isKeyFrame = (ptsAndFlags and FLAG_KEY_FRAME) != 0L
                val pts = if (isConfig) 0L else (ptsAndFlags and PTS_MASK)

                val sink = rawPacketSink
                if (sink != null) {
                    try {
                        val copy = ByteArray(packetSize)
                        System.arraycopy(packetData, 0, copy, 0, packetSize)
                        sink(copy, packetSize, isConfig, isKeyFrame, pts)
                    } catch (_: Throwable) {}
                }

                if (isConfig) {
                    val configBytes = ByteArray(packetSize)
                    System.arraycopy(packetData, 0, configBytes, 0, packetSize)

                    val isNewConfig = hasReceivedInitialConfig && cachedConfigData != null && !cachedConfigData!!.contentEquals(configBytes)
                    cachedConfigData = configBytes

                    if (!isNewConfig && hasReceivedInitialConfig) {
                        continue
                    }
                    hasReceivedInitialConfig = true
                    Log.d(TAG, "SPS/PPS config queued into decoder (${configBytes.size} bytes)")
                }

                var flags = 0
                if (isConfig) flags = flags or MediaCodec.BUFFER_FLAG_CODEC_CONFIG
                if (isKeyFrame) flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME

                var inputIndex = -1
                var targetCodec: MediaCodec? = null
                var retries = 0

                while (inputIndex < 0 && isRunning && isActive && retries < 24) {
                    synchronized(codecLock) {
                        targetCodec = mediaCodec
                        if (targetCodec != null && isRunning && isActive) {
                            inputIndex = try {
                                targetCodec!!.dequeueInputBuffer(8_000)
                            } catch (_: Exception) {
                                -1
                            }
                        }
                    }
                    if (inputIndex < 0 && isRunning && isActive) {
                        retries++
                        delay(4)
                    }
                }

                if (inputIndex >= 0 && isRunning && isActive) {
                    synchronized(codecLock) {
                        val codec = mediaCodec
                        if (codec != null && codec == targetCodec && isRunning && isActive) {
                            try {
                                val inputBuffer: ByteBuffer? = codec.getInputBuffer(inputIndex)
                                if (inputBuffer != null) {
                                    inputBuffer.clear()
                                    inputBuffer.put(packetData, 0, packetSize)
                                    codec.queueInputBuffer(inputIndex, 0, packetSize, pts, flags)
                                }
                            } catch (e: Exception) {
                                Log.w(TAG, "Error queuing input buffer: ${e.message}")
                            }
                        }
                    }
                }
            } catch (e: IllegalStateException) {
                if (!isRunning || !isActive) break
                delay(12)
            } catch (e: java.io.IOException) {
                if (!isRunning || !isActive) break
                throw e
            }
        }
    }

    private fun handleFormatChanged(codec: MediaCodec) {
        try {
            val newFormat = codec.outputFormat
            var newWidth = if (newFormat.containsKey(MediaFormat.KEY_WIDTH)) newFormat.getInteger(MediaFormat.KEY_WIDTH) else 0
            var newHeight = if (newFormat.containsKey(MediaFormat.KEY_HEIGHT)) newFormat.getInteger(MediaFormat.KEY_HEIGHT) else 0

            if (newFormat.containsKey("crop-right") && newFormat.containsKey("crop-left")) {
                val cropWidth = newFormat.getInteger("crop-right") - newFormat.getInteger("crop-left") + 1
                if (cropWidth > 0) newWidth = cropWidth
            }
            if (newFormat.containsKey("crop-bottom") && newFormat.containsKey("crop-top")) {
                val cropHeight = newFormat.getInteger("crop-bottom") - newFormat.getInteger("crop-top") + 1
                if (cropHeight > 0) newHeight = cropHeight
            }

            if (newWidth > 0 && newHeight > 0) {
                onDimensionChanged(newWidth, newHeight)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error handling output format change: ${e.message}")
        }
    }

    fun notifySurfaceDestroyed() {
        hasValidSurface = false
        stopInternal()
    }

    fun setOutputSurface(newSurface: Surface) {
        surface = newSurface
        hasValidSurface = newSurface.isValid
        synchronized(codecLock) {
            recreateCodecOnSurface(newSurface)
        }
    }

    private fun recreateCodecOnSurface(newSurface: Surface) {
        val format = cachedFormat ?: return
        val mimeType = cachedMimeType ?: return
        val configData = cachedConfigData

        try {
            mediaCodec?.stop()
            mediaCodec?.release()
        } catch (_: Exception) {}
        mediaCodec = null

        try {
            if (configData != null) {
                try {
                    format.setByteBuffer("csd-0", ByteBuffer.wrap(configData))
                } catch (_: Exception) {}
            }

            val newCodec = MediaCodec.createDecoderByType(mimeType)
            newCodec.configure(format, newSurface, null, 0)
            newCodec.start()

            if (configData != null) {
                try {
                    val inputIndex = newCodec.dequeueInputBuffer(50_000)
                    if (inputIndex >= 0) {
                        val inputBuffer = newCodec.getInputBuffer(inputIndex)
                        if (inputBuffer != null) {
                            inputBuffer.clear()
                            inputBuffer.put(configData)
                            newCodec.queueInputBuffer(inputIndex, 0, configData.size, 0, MediaCodec.BUFFER_FLAG_CODEC_CONFIG)
                        }
                    }
                } catch (_: Exception) {}
            }

            mediaCodec = newCodec
            hasValidSurface = newSurface.isValid
            Log.d(TAG, "MediaCodec recreated cleanly on new surface")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to recreate MediaCodec on new surface", e)
        }
    }

    fun stop() {
        if (!isRunning) return
        isRunning = false
        renderJob?.cancel()
        renderJob = null
        feederJob?.cancel()
        feederJob = null
        stopInternal()
    }

    private fun stopInternal() {
        synchronized(codecLock) {
            try {
                mediaCodec?.stop()
            } catch (_: Exception) {}
            try {
                mediaCodec?.release()
            } catch (_: Exception) {}
            mediaCodec = null
        }
    }
}
