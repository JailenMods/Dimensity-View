package com.dimensity.view.video

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.view.Surface
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

class VideoDecoder(
    private val onDecodedFrame: () -> Unit,
    private val onRequestKeyframe: () -> Unit = {}
) {
    private class EncodedFrame(
        val data: ByteArray,
        val isConfig: Boolean,
        val isKeyframe: Boolean,
        val isHevc: Boolean
    )

    private val lock = ReentrantLock()
    private val cond = lock.newCondition()
    private val queue = ArrayDeque<EncodedFrame>(8)

    private var desiredSurface: Surface? = null
    private var desiredWidth = 1920
    private var desiredHeight = 1080
    private var desiredHevc = true
    private var desiredFps = 60
    private var dirty = false
    private var alive = true
    private var pendingDetachLatch: CountDownLatch? = null

    private var codec: MediaCodec? = null
    private var activeSurface: Surface? = null
    private var activeWidth = 0
    private var activeHeight = 0
    private var activeHevc = true
    private var activeFps = 60
    private var hasConfig = false
    private var waitingForKeyframe = true
    private val configNalus = mutableListOf<ByteArray>()
    private var lastConfigBytes: ByteArray? = null

    private val worker = thread(
        name = "DV-Codec",
        isDaemon = true,
        priority = Thread.NORM_PRIORITY + 2
    ) {
        runLoop()
    }

    fun attachSurface(newSurface: Surface?, fps: Int) {
        var latch: CountDownLatch? = null
        lock.withLock {
            if (!alive) return
            desiredSurface = newSurface
            desiredFps = fps.coerceIn(15, 120)
            dirty = true
            if (newSurface == null) {
                pendingDetachLatch?.countDown()
                latch = CountDownLatch(1).also { pendingDetachLatch = it }
            }
            cond.signal()
        }
        // Espera breve solo al destruir la Surface; nunca dispara ANR
        latch?.let { runCatching { it.await(250, TimeUnit.MILLISECONDS) } }
    }

    fun updateStreamParams(w: Int, h: Int, hevc: Boolean, fps: Int) {
        val safeW = w.coerceAtLeast(320)
        val safeH = h.coerceAtLeast(240)
        val safeFps = fps.coerceIn(15, 120)
        lock.withLock {
            if (!alive) return
            if (safeW == desiredWidth && safeH == desiredHeight && hevc == desiredHevc && safeFps == desiredFps) {
                return
            }
            desiredWidth = safeW
            desiredHeight = safeH
            desiredHevc = hevc
            desiredFps = safeFps
            dirty = true
            cond.signal()
        }
    }

    fun submitFrame(data: ByteArray, isConfig: Boolean, isKeyframe: Boolean, frameIsHevc: Boolean) {
        lock.withLock {
            if (!alive) return
            if (frameIsHevc != desiredHevc) {
                desiredHevc = frameIsHevc
                dirty = true
            }
            if (isKeyframe) {
                queue.removeAll { !it.isConfig }
            } else if (!isConfig && queue.size >= 4) {
                val idx = queue.indexOfFirst { !it.isConfig }
                if (idx >= 0) queue.removeAt(idx)
            }
            queue.addLast(EncodedFrame(data, isConfig, isKeyframe, frameIsHevc))
            cond.signal()
        }
    }

    fun release() {
        lock.withLock {
            alive = false
            desiredSurface = null
            dirty = true
            queue.clear()
            cond.signal()
        }
        worker.interrupt()
    }

    private fun runLoop() {
        val info = MediaCodec.BufferInfo()
        while (true) {
            var shouldRun = true
            var needApply = false
            var tSurface: Surface? = null
            var tW = 1920
            var tH = 1080
            var tHevc = true
            var tFps = 60
            var detachLatch: CountDownLatch? = null

            lock.withLock {
                shouldRun = alive
                if (shouldRun && dirty) {
                    needApply = true
                    tSurface = desiredSurface
                    tW = desiredWidth
                    tH = desiredHeight
                    tHevc = desiredHevc
                    tFps = desiredFps
                    dirty = false
                    detachLatch = pendingDetachLatch
                    pendingDetachLatch = null
                } else if (shouldRun && codec == null && queue.isEmpty()) {
                    runCatching { cond.await(40, TimeUnit.MILLISECONDS) }
                }
            }

            if (!shouldRun) break

            if (needApply) {
                applyDesiredState(tSurface, tW, tH, tHevc, tFps)
                detachLatch?.countDown()
            }

            val mc = codec
            if (mc == null) {
                // Aun sin Surface, guarda VPS/SPS/PPS y descarta video viejo
                drainConfigOnly()
                continue
            }

            try {
                feedInput(mc)
                drainOutput(mc, info)
            } catch (_: Exception) {
                releaseCodec()
                waitingForKeyframe = true
                onRequestKeyframe()
                runCatching { Thread.sleep(40) }
            }
        }

        releaseCodec()
        lock.withLock {
            pendingDetachLatch?.countDown()
            pendingDetachLatch = null
        }
    }

    private fun applyDesiredState(surface: Surface?, w: Int, h: Int, hevc: Boolean, fps: Int) {
        if (surface == null || !surface.isValid) {
            releaseCodec()
            activeSurface = null
            return
        }
        val codecChanged = hevc != activeHevc
        if (codecChanged) {
            configNalus.clear()
            lastConfigBytes = null
            hasConfig = false
        }
        if (codec == null || surface != activeSurface || w != activeWidth || h != activeHeight || codecChanged) {
            reconfigureCodec(surface, w, h, hevc, fps)
        } else if (fps != activeFps) {
            applySurfaceFrameRate(surface, fps)
            activeFps = fps
        }
    }

    private fun reconfigureCodec(surface: Surface, w: Int, h: Int, hevc: Boolean, fps: Int) {
        releaseCodec()
        val mime = if (hevc) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
        runCatching {
            applySurfaceFrameRate(surface, fps)
            val mc = MediaCodec.createDecoderByType(mime)
            val format = MediaFormat.createVideoFormat(mime, w, h).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                }
                setInteger(MediaFormat.KEY_PRIORITY, 0)
                setInteger(MediaFormat.KEY_OPERATING_RATE, (fps * 2).coerceIn(60, 240))
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, (w * h).coerceAtLeast(1024 * 1024))
            }
            mc.configure(format, surface, null, 0)
            mc.start()

            codec = mc
            activeSurface = surface
            activeWidth = w
            activeHeight = h
            activeHevc = hevc
            activeFps = fps
            waitingForKeyframe = true

            for (cfg in configNalus) {
                queueConfig(mc, cfg)
            }
            onRequestKeyframe()
        }.onFailure {
            releaseCodec()
        }
    }

    private fun drainConfigOnly() {
        while (true) {
            val frame = lock.withLock { if (queue.isNotEmpty()) queue.removeFirst() else null } ?: break
            if (frame.isConfig && frame.isHevc == desiredHevc) {
                storeConfig(frame.data)
            }
        }
    }

    private fun storeConfig(data: ByteArray): Boolean {
        val prev = lastConfigBytes
        if (prev != null && prev.contentEquals(data)) return false
        lastConfigBytes = data
        if (configNalus.sumOf { it.size } > 4096) configNalus.clear()
        configNalus.add(data)
        hasConfig = true
        return true
    }

    private fun feedInput(mc: MediaCodec) {
        repeat(4) {
            val frame = lock.withLock { queue.firstOrNull() } ?: return
            if (frame.isHevc != activeHevc) {
                lock.withLock {
                    desiredHevc = frame.isHevc
                    dirty = true
                }
                return
            }
            if (frame.isConfig) {
                lock.withLock { if (queue.isNotEmpty()) queue.removeFirst() }
                if (storeConfig(frame.data)) {
                    queueConfig(mc, frame.data)
                }
                return@repeat
            }
            if ((!hasConfig && !frame.isKeyframe) || (waitingForKeyframe && !frame.isKeyframe)) {
                lock.withLock { if (queue.isNotEmpty()) queue.removeFirst() }
                return@repeat
            }

            val inIdx = mc.dequeueInputBuffer(0)
            if (inIdx < 0) return

            lock.withLock { if (queue.isNotEmpty()) queue.removeFirst() }
            waitingForKeyframe = false

            val buf = mc.getInputBuffer(inIdx) ?: run {
                mc.queueInputBuffer(inIdx, 0, 0, 0L, 0)
                return@repeat
            }
            buf.clear()
            if (frame.data.size <= buf.capacity()) {
                buf.put(frame.data)
                val flags = if (frame.isKeyframe) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                mc.queueInputBuffer(inIdx, 0, frame.data.size, System.nanoTime() / 1000L, flags)
            } else {
                mc.queueInputBuffer(inIdx, 0, 0, 0L, 0)
            }
        }
    }

    private fun queueConfig(mc: MediaCodec, data: ByteArray) {
        val inIdx = mc.dequeueInputBuffer(5_000)
        if (inIdx < 0) return
        val buf = mc.getInputBuffer(inIdx) ?: return
        buf.clear()
        if (data.size <= buf.capacity()) {
            buf.put(data)
            mc.queueInputBuffer(inIdx, 0, data.size, 0L, MediaCodec.BUFFER_FLAG_CODEC_CONFIG)
        }
    }

    private fun drainOutput(mc: MediaCodec, info: MediaCodec.BufferInfo) {
        var outIdx = mc.dequeueOutputBuffer(info, 2_000)
        while (outIdx >= 0) {
            mc.releaseOutputBuffer(outIdx, true)
            onDecodedFrame()
            outIdx = mc.dequeueOutputBuffer(info, 0)
        }
    }

    private fun applySurfaceFrameRate(s: Surface, fps: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                s.setFrameRate(fps.toFloat(), Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
            }
        }
    }

    private fun releaseCodec() {
        val mc = codec ?: return
        codec = null
        runCatching { mc.stop() }
        runCatching { mc.release() }
    }
}