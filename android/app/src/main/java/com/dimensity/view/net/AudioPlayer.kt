package com.dimensity.view.net

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class AudioPlayer {
    private val socket = DatagramSocket(0).apply {
        receiveBufferSize = 256 * 1024
        soTimeout = 250
    }
    val localPort: Int get() = socket.localPort

    private val running = AtomicBoolean(false)
    @Volatile var muted: Boolean = true
    private var worker: Thread? = null
    private var track: AudioTrack? = null
    private var currentSampleRate = 0

    fun start() {
        if (!running.compareAndSet(false, true)) return
        worker = thread(name = "DV-AudioRx", isDaemon = true, priority = Thread.MAX_PRIORITY) {
            val buf = ByteArray(2048)
            val pkt = DatagramPacket(buf, buf.size)
            while (running.get()) {
                try {
                    socket.receive(pkt)
                    if (muted || pkt.length < 8) continue
                    if (buf[0] != 0x44.toByte() || buf[1] != 0x41.toByte()) continue // "DA"
                    val srKhz = buf[4].toInt() and 0xFF
                    val sampleRate = if (srKhz == 44) 44100 else (srKhz * 1000).coerceIn(16000, 96000)
                    val payloadLen = ((buf[6].toInt() and 0xFF) shl 8) or (buf[7].toInt() and 0xFF)
                    if (8 + payloadLen > pkt.length) continue

                    val at = ensureTrack(sampleRate)
                    at?.write(buf, 8, payloadLen, AudioTrack.WRITE_NON_BLOCKING)
                } catch (_: Exception) {
                    // timeout or closed
                }
            }
            releaseTrack()
        }
    }

    private fun ensureTrack(sampleRate: Int): AudioTrack? {
        if (track != null && currentSampleRate == sampleRate) return track
        releaseTrack()
        currentSampleRate = sampleRate
        return runCatching {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes((minBuf * 2).coerceAtLeast(3840))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build().also {
                    it.play()
                    track = it
                }
        }.getOrNull()
    }

    private fun releaseTrack() {
        track?.let {
            runCatching { it.pause(); it.flush(); it.release() }
        }
        track = null
    }

    fun stop() {
        running.set(false)
        runCatching { socket.close() }
        worker?.interrupt()
    }
}
