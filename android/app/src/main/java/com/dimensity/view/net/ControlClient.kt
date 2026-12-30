package com.dimensity.view.net

import android.os.Build
import com.dimensity.view.model.MonitorInfo
import com.dimensity.view.model.StreamConfig
import com.dimensity.view.model.toMonitorList
import com.dimensity.view.model.toStringList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket

data class AuthResponse(
    val ok: Boolean,
    val reason: String,
    val hostName: String,
    val monitors: List<MonitorInfo>,
    val encoders: List<String>,
    val activeConfig: StreamConfig
)

data class ServerStats(
    val encodeFps: Float,
    val bitrateKbps: Int,
    val encoderName: String,
    val codec: String,
    val width: Int,
    val height: Int
)

class ControlClient(
    private val onStats: (ServerStats) -> Unit,
    private val onPong: (Long) -> Unit,
    private val onClipboard: (String) -> Unit,
    private val onDisconnected: (String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sendQueue = Channel<ByteArray>(capacity = 512)
    private var socket: Socket? = null
    private var ioJob: Job? = null
    @Volatile private var closed = false

    fun connect(
        ip: String,
        port: Int,
        pin: String,
        udpVideoPort: Int,
        udpAudioPort: Int,
        onResult: (AuthResponse) -> Unit
    ) {
        ioJob = scope.launch {
            try {
                val s = Socket()
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(ip, port), 4500)
                s.soTimeout = 0
                socket = s

                val out = DataOutputStream(s.getOutputStream())
                val inp = DataInputStream(s.getInputStream())

                // Send Auth
                val auth = JSONObject().apply {
                    put("type", "Auth")
                    put("pin", pin)
                    put("device_name", "${Build.MANUFACTURER} ${Build.MODEL}")
                    put("udp_video_port", udpVideoPort)
                    put("udp_audio_port", udpAudioPort)
                }.toString().toByteArray(Charsets.UTF_8)
                out.writeInt(auth.size)
                out.write(auth)
                out.flush()

                // Read AuthResult
                s.soTimeout = 5000
                val len = inp.readInt()
                if (len <= 0 || len > 4 * 1024 * 1024) throw IllegalStateException("Respuesta inválida")
                val payload = ByteArray(len)
                inp.readFully(payload)
                s.soTimeout = 0

                val obj = JSONObject(String(payload, Charsets.UTF_8))
                val resp = AuthResponse(
                    ok = obj.optBoolean("ok", false),
                    reason = obj.optString("reason", "Error desconocido"),
                    hostName = obj.optString("host_name", ip),
                    monitors = obj.optJSONArray("monitors")?.toMonitorList().orEmpty(),
                    encoders = obj.optJSONArray("encoders")?.toStringList().orEmpty(),
                    activeConfig = obj.optJSONObject("active_config")?.let { StreamConfig.fromJson(it) } ?: StreamConfig()
                )
                onResult(resp)
                if (!resp.ok) {
                    close()
                    return@launch
                }

                // Writer coroutine
                val writer = launch {
                    for (bytes in sendQueue) {
                        out.writeInt(bytes.size)
                        out.write(bytes)
                        out.flush()
                    }
                }

                // Ping coroutine
                val pinger = launch {
                    while (isActive && !closed) {
                        sendJson(JSONObject().put("type", "Ping").put("ts_ms", System.currentTimeMillis()))
                        delay(1500)
                    }
                }

                // Reader loop
                while (isActive && !closed) {
                    val mLen = inp.readInt()
                    if (mLen <= 0 || mLen > 4 * 1024 * 1024) break
                    val buf = ByteArray(mLen)
                    inp.readFully(buf)
                    val msg = JSONObject(String(buf, Charsets.UTF_8))
                    when (msg.optString("type")) {
                        "Pong" -> {
                            val ts = msg.optLong("ts_ms", 0L)
                            if (ts > 0L) onPong((System.currentTimeMillis() - ts).coerceAtLeast(0L))
                        }
                        "Stats" -> {
                            onStats(
                                ServerStats(
                                    encodeFps = msg.optDouble("encode_fps", 0.0).toFloat(),
                                    bitrateKbps = msg.optInt("bitrate_kbps", 0),
                                    encoderName = msg.optString("encoder_name", "-"),
                                    codec = msg.optString("codec", "hevc"),
                                    width = msg.optInt("width", 1920),
                                    height = msg.optInt("height", 1080)
                                )
                            )
                        }
                        "ClipboardData" -> {
                            onClipboard(msg.optString("text", ""))
                        }
                    }
                }
                writer.cancel()
                pinger.cancel()
                if (!closed) onDisconnected("Conexión cerrada por el PC")
            } catch (e: Exception) {
                if (!closed) onDisconnected(e.message ?: "Error de red")
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    private fun sendJson(obj: JSONObject) {
        if (closed) return
        sendQueue.trySend(obj.toString().toByteArray(Charsets.UTF_8))
    }

    fun mouseMoveRel(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        sendJson(JSONObject().put("type", "MouseMoveRel").put("dx", dx).put("dy", dy))
    }

    fun mouseMoveAbs(x: Float, y: Float) {
        sendJson(JSONObject().put("type", "MouseMoveAbs").put("x", x.toDouble()).put("y", y.toDouble()))
    }

    fun mouseButton(button: Int, down: Boolean) {
        sendJson(JSONObject().put("type", "MouseButton").put("button", button).put("down", down))
    }

    fun mouseClick(button: Int) {
        mouseButton(button, true)
        mouseButton(button, false)
    }

    fun mouseWheel(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        sendJson(JSONObject().put("type", "MouseWheel").put("dx", dx).put("dy", dy))
    }

    fun sendKey(scancode: Int, extended: Boolean, down: Boolean) {
        sendJson(
            JSONObject()
                .put("type", "Key")
                .put("scancode", scancode)
                .put("extended", extended)
                .put("down", down)
        )
    }

    fun sendText(text: String) {
        if (text.isEmpty()) return
        sendJson(JSONObject().put("type", "Text").put("text", text))
    }

    fun sendMediaKey(vk: Int) {
        sendJson(JSONObject().put("type", "MediaKey").put("vk", vk))
    }

    fun sendCombo(keys: List<Pair<Int, Boolean>>) {
        val arr = JSONArray()
        for ((sc, ext) in keys) {
            arr.put(JSONObject().put("scancode", sc).put("extended", ext))
        }
        sendJson(JSONObject().put("type", "Combo").put("keys", arr))
    }

    fun setStreamControl(videoEnabled: Boolean, audioEnabled: Boolean) {
        sendJson(
            JSONObject()
                .put("type", "StreamControl")
                .put("video_enabled", videoEnabled)
                .put("audio_enabled", audioEnabled)
        )
    }

    fun updateConfig(config: StreamConfig) {
        sendJson(JSONObject().put("type", "UpdateConfig").put("config", config.toJson()))
    }

    fun requestKeyframe() {
        sendJson(JSONObject().put("type", "RequestKeyframe"))
    }

    fun setClipboard(text: String) {
        sendJson(JSONObject().put("type", "ClipboardSet").put("text", text))
    }

    fun getClipboard() {
        sendJson(JSONObject().put("type", "ClipboardGet"))
    }

    fun powerAction(action: String) {
        sendJson(JSONObject().put("type", "PowerAction").put("action", action))
    }

    fun close() {
        closed = true
        sendQueue.close()
        runCatching { socket?.close() }
        ioJob?.cancel()
        scope.cancel()
    }
}
