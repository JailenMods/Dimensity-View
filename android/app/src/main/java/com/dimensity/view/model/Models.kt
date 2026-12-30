package com.dimensity.view.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class MonitorInfo(
    val index: Int,
    val name: String,
    val width: Int,
    val height: Int,
    val isPrimary: Boolean
) {
    companion object {
        fun fromJson(o: JSONObject) = MonitorInfo(
            index = o.optInt("index", 0),
            name = o.optString("name", "Monitor"),
            width = o.optInt("width", 1920),
            height = o.optInt("height", 1080),
            isPrimary = o.optBoolean("is_primary", false)
        )
    }
}

data class HostInfo(
    val name: String,
    val ip: String,
    val tcpPort: Int = 48621,
    val version: String = "1.0.0",
    val monitors: List<MonitorInfo> = emptyList(),
    val encoders: List<String> = emptyList(),
    val lastSeenMs: Long = System.currentTimeMillis()
)

data class StreamConfig(
    val monitorIndex: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 60,
    val bitrateMbps: Int = 18,
    val codec: String = "hevc",
    val encoder: String = "auto",
    val drawCursor: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("monitor_index", monitorIndex)
        put("width", width)
        put("height", height)
        put("fps", fps)
        put("bitrate_mbps", bitrateMbps)
        put("codec", codec)
        put("encoder", encoder)
        put("draw_cursor", drawCursor)
    }

    companion object {
        fun fromJson(o: JSONObject) = StreamConfig(
            monitorIndex = o.optInt("monitor_index", 0),
            width = o.optInt("width", 0),
            height = o.optInt("height", 0),
            fps = o.optInt("fps", 60),
            bitrateMbps = o.optInt("bitrate_mbps", 18),
            codec = o.optString("codec", "hevc"),
            encoder = o.optString("encoder", "auto"),
            drawCursor = o.optBoolean("draw_cursor", true)
        )
    }
}

enum class AspectMode(val label: String) {
    AUTO("Auto"),
    FIT("Ajustar"),
    FILL("Rellenar"),
    STRETCH("Estirar")
}

enum class MouseMode(val label: String) {
    TRACKPAD("Trackpad"),
    DIRECT("Táctil")
}

enum class OrientationPref(val label: String) {
    AUTO("Auto"),
    LANDSCAPE("Horizontal"),
    PORTRAIT("Vertical")
}

data class QuickProfile(
    val id: String,
    val label: String,
    val subtitle: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrateMbps: Int,
    val codec: String,
    val controlOnly: Boolean = false
)

val QUICK_PROFILES = listOf(
    QuickProfile("balanced", "Balanceado", "1080p • 60 FPS", 1920, 1080, 60, 18, "hevc"),
    QuickProfile("ultra", "Ultra", "Nativa • 100 FPS • HEVC", 0, 0, 100, 32, "hevc"),
    QuickProfile("smooth", "Fluido", "720p • 60 FPS", 1280, 720, 60, 10, "h264"),
    QuickProfile("control", "Solo Control", "Sin video • Trackpad", 1280, 720, 30, 6, "h264", controlOnly = true)
)

data class Telemetry(
    val decodeFps: Float = 0f,
    val encodeFps: Float = 0f,
    val rttMs: Long = 0,
    val bitrateKbps: Int = 0,
    val encoderName: String = "-",
    val codec: String = "hevc",
    val width: Int = 1920,
    val height: Int = 1080,
    val packetLossPct: Float = 0f
)

data class ConnectionRequest(
    val ip: String,
    val port: Int,
    val pin: String,
    val hostName: String,
    val initialConfig: StreamConfig,
    val controlOnly: Boolean
)

class AppPrefs(context: Context) {
    private val sp = context.getSharedPreferences("dimensity_view_prefs", Context.MODE_PRIVATE)

    var lastIp: String
        get() = sp.getString("last_ip", "") ?: ""
        set(v) = sp.edit().putString("last_ip", v).apply()

    var lastPort: Int
        get() = sp.getInt("last_port", 48621)
        set(v) = sp.edit().putInt("last_port", v).apply()

    var lastPin: String
        get() = sp.getString("last_pin", "") ?: ""
        set(v) = sp.edit().putString("last_pin", v).apply()

    var sensitivity: Float
        get() = sp.getFloat("sensitivity", 1.55f)
        set(v) = sp.edit().putFloat("sensitivity", v).apply()

    var aspectMode: AspectMode
        get() = runCatching { AspectMode.valueOf(sp.getString("aspect_mode", "AUTO")!!) }.getOrDefault(AspectMode.AUTO)
        set(v) = sp.edit().putString("aspect_mode", v.name).apply()

    var mouseMode: MouseMode
        get() = runCatching { MouseMode.valueOf(sp.getString("mouse_mode", "TRACKPAD")!!) }.getOrDefault(MouseMode.TRACKPAD)
        set(v) = sp.edit().putString("mouse_mode", v.name).apply()

    var showHud: Boolean
        get() = sp.getBoolean("show_hud", true)
        set(v) = sp.edit().putBoolean("show_hud", v).apply()

    var selectedProfileId: String
        get() = sp.getString("profile_id", "balanced") ?: "balanced"
        set(v) = sp.edit().putString("profile_id", v).apply()
}

fun JSONArray.toMonitorList(): List<MonitorInfo> {
    val out = mutableListOf<MonitorInfo>()
    for (i in 0 until length()) {
        optJSONObject(i)?.let { out.add(MonitorInfo.fromJson(it)) }
    }
    return out
}

fun JSONArray.toStringList(): List<String> {
    val out = mutableListOf<String>()
    for (i in 0 until length()) {
        optString(i)?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
    }
    return out
}
