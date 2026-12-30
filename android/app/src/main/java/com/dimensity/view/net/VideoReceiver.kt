package com.dimensity.view.net

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

private const val FLAG_CONFIG = 1 shl 0
private const val FLAG_KEYFRAME = 1 shl 1
private const val FLAG_HEVC = 1 shl 2

class VideoReceiver(
    private val onFrame: (data: ByteArray, isConfig: Boolean, isKeyframe: Boolean, isHevc: Boolean) -> Unit,
    private val onRequestKeyframe: () -> Unit,
    private val onLossUpdate: (Float) -> Unit
) {
    private val socket = DatagramSocket(0).apply {
        receiveBufferSize = 2 * 1024 * 1024
        soTimeout = 200
    }
    val localPort: Int get() = socket.localPort

    private val running = AtomicBoolean(false)
    private var worker: Thread? = null

    private class PendingFrame(
        val flags: Int,
        val chunkCount: Int,
        val createdMs: Long
    ) {
        val chunks = arrayOfNulls<ByteArray>(chunkCount)
        var received = 0
        var totalBytes = 0
    }

    fun start() {
        if (!running.compareAndSet(false, true)) return
        worker = thread(name = "DV-VideoRx", isDaemon = true, priority = Thread.NORM_PRIORITY + 2) {
            val buf = ByteArray(2048)
            val pkt = DatagramPacket(buf, buf.size)
            val pending = LinkedHashMap<Long, PendingFrame>()
            var lastEmittedId = -1L
	    var lastConfigFrameId = -1L
            var lastKfReqMs = 0L
            var framesOk = 0
            var framesDropped = 0
            var lastLossReport = System.currentTimeMillis()

            while (running.get()) {
                try {
                    socket.receive(pkt)
                    if (pkt.length < 16) continue
                    if (buf[0] != 0x44.toByte() || buf[1] != 0x56.toByte()) continue // "DV"

                    val bb = ByteBuffer.wrap(buf, 0, pkt.length)
                    val flags = bb.get(2).toInt() and 0xFF
                    val frameId = bb.getInt(4).toLong() and 0xFFFFFFFFL
                    val chunkIdx = bb.getShort(8).toInt() and 0xFFFF
                    val chunkCount = bb.getShort(10).toInt() and 0xFFFF
                    val payloadLen = bb.getShort(12).toInt() and 0xFFFF

                    if (chunkCount == 0 || chunkIdx >= chunkCount || 16 + payloadLen > pkt.length) continue

                    val isConfig = (flags and FLAG_CONFIG) != 0
                    val isKeyframe = (flags and FLAG_KEYFRAME) != 0
                    val isHevc = (flags and FLAG_HEVC) != 0

                    // Fast path for single-packet NALUs (common for config & small P-frames)
                    if (chunkCount == 1) {
		       if (isConfig) {
        		if (frameId == lastConfigFrameId) continue
        			lastConfigFrameId = frameId
    				}
                        if (frameId > lastEmittedId || isConfig) {
                            if (frameId > lastEmittedId) {
                                // Drop stale incomplete older frames
                                val it = pending.entries.iterator()
                                while (it.hasNext()) {
                                    if (it.next().key < frameId) {
                                        it.remove()
                                        framesDropped++
                                    }
                                }
                                lastEmittedId = frameId
                            }
                            val data = buf.copyOfRange(16, 16 + payloadLen)
                            framesOk++
                            onFrame(data, isConfig, isKeyframe, isHevc)
                        }
                        continue
                    }

                    if (frameId <= lastEmittedId && !isConfig) continue

                    val now = System.currentTimeMillis()
                    val pf = pending.getOrPut(frameId) { PendingFrame(flags, chunkCount, now) }
                    if (pf.chunks[chunkIdx] == null) {
                        val copy = buf.copyOfRange(16, 16 + payloadLen)
                        pf.chunks[chunkIdx] = copy
                        pf.received++
                        pf.totalBytes += payloadLen
                    }

                    if (pf.received == pf.chunkCount) {
                        val assembled = ByteArray(pf.totalBytes)
                        var offset = 0
                        for (c in pf.chunks) {
                            if (c != null) {
                                System.arraycopy(c, 0, assembled, offset, c.size)
                                offset += c.size
                            }
                        }
                        pending.remove(frameId)
                        if (frameId > lastEmittedId) {
                            val it = pending.entries.iterator()
                            var droppedAny = false
                            while (it.hasNext()) {
                                if (it.next().key < frameId) {
                                    it.remove()
                                    framesDropped++
                                    droppedAny = true
                                }
                            }
                            if (droppedAny && !isKeyframe && now - lastKfReqMs > 600L) {
                                lastKfReqMs = now
                                onRequestKeyframe()
                            }
                            lastEmittedId = frameId
                        }
                        framesOk++
                        onFrame(assembled, isConfig, isKeyframe, isHevc)
                    } else if (pending.size > 4) {
                        // Prevent unbounded buildup on severe Wi-Fi congestion
                        val oldestKey = pending.keys.first()
                        pending.remove(oldestKey)
                        framesDropped++
                        if (now - lastKfReqMs > 600L) {
                            lastKfReqMs = now
                            onRequestKeyframe()
                        }
                    }

                    if (now - lastLossReport >= 1500L) {
                        val total = framesOk + framesDropped
                        val pct = if (total > 0) (framesDropped * 100f / total) else 0f
                        onLossUpdate(pct)
                        framesOk = 0
                        framesDropped = 0
                        lastLossReport = now
                    }
                } catch (_: Exception) {
                    // timeout or socket closed
                }
            }
        }
    }

    fun stop() {
        running.set(false)
        runCatching { socket.close() }
        worker?.interrupt()
    }
}
