package com.dimensity.view.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dimensity.view.model.AspectMode
import com.dimensity.view.model.MonitorInfo
import com.dimensity.view.model.OrientationPref
import com.dimensity.view.model.StreamConfig
import com.dimensity.view.ui.theme.BorderGlass
import com.dimensity.view.ui.theme.CyanAccent
import com.dimensity.view.ui.theme.RedDanger
import com.dimensity.view.ui.theme.SurfaceCard
import com.dimensity.view.ui.theme.TextMuted
import com.dimensity.view.ui.theme.TextPrimary
import com.dimensity.view.ui.theme.VioletAccent

@Composable
fun SettingsDrawer(
    hostName: String,
    monitors: List<MonitorInfo>,
    config: StreamConfig,
    aspectMode: AspectMode,
    orientationPref: OrientationPref,
    sensitivity: Float,
    showHud: Boolean,
    onAspectChange: (AspectMode) -> Unit,
    onOrientationChange: (OrientationPref) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onShowHudChange: (Boolean) -> Unit,
    onApplyConfig: (StreamConfig) -> Unit,
    onResetZoom: () -> Unit,
    onSendClipboard: () -> Unit,
    onGetClipboard: () -> Unit,
    onPowerAction: (String) -> Unit,
    onDisconnect: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var draft by remember(config) { mutableStateOf(config) }
    var confirmPower by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .width(320.dp)
            .fillMaxHeight()
            .background(Color(0xF50B101E))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Ajustes", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(hostName, color = TextMuted, fontSize = 12.sp)
            }
            TextButton(onClick = onClose) { Text("Listo", color = CyanAccent) }
        }

        // Aspect Ratio
        SectionLabel("Relación de aspecto")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            AspectMode.entries.forEach { m ->
                ChoiceChip(m.label, m == aspectMode) { onAspectChange(m) }
            }
        }
        OutlinedButton(
            onClick = onResetZoom,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, BorderGlass)
        ) {
            Text("Restablecer zoom / paneo", color = TextPrimary, fontSize = 12.sp)
        }

        // Orientation
        SectionLabel("Orientación")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OrientationPref.entries.forEach { o ->
                ChoiceChip(o.label, o == orientationPref) { onOrientationChange(o) }
            }
        }

        // Monitor
        if (monitors.size > 1) {
            SectionLabel("Monitor")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                monitors.forEach { m ->
                    ChoiceChip(m.name, draft.monitorIndex == m.index) {
                        draft = draft.copy(monitorIndex = m.index)
                    }
                }
            }
        }

        // Resolution
        SectionLabel("Resolución")
        val resOpts = listOf(
            "Nativa" to (0 to 0),
            "1080p" to (1920 to 1080),
            "900p" to (1600 to 900),
            "720p" to (1280 to 720)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            resOpts.forEach { (label, pair) ->
                ChoiceChip(label, draft.width == pair.first && draft.height == pair.second) {
                    draft = draft.copy(width = pair.first, height = pair.second)
                }
            }
        }

        // FPS
        SectionLabel("FPS objetivo")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            listOf(30, 60, 90, 100, 120).forEach { f ->
                ChoiceChip("$f", draft.fps == f) { draft = draft.copy(fps = f) }
            }
        }

        // Bitrate
        SectionLabel("Bitrate: ${draft.bitrateMbps} Mbps")
        Slider(
            value = draft.bitrateMbps.toFloat(),
            onValueChange = { draft = draft.copy(bitrateMbps = it.toInt()) },
            valueRange = 4f..60f,
            steps = 27,
            colors = SliderDefaults.colors(thumbColor = CyanAccent, activeTrackColor = CyanAccent)
        )

        // Codec & Encoder
        SectionLabel("Códec de video")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ChoiceChip("HEVC (H.265)", draft.codec == "hevc") { draft = draft.copy(codec = "hevc") }
            ChoiceChip("H.264", draft.codec == "h264") { draft = draft.copy(codec = "h264") }
        }

        SectionLabel("Encoder PC")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            listOf("auto" to "Auto", "nvenc" to "NVENC", "amf" to "AMF", "qsv" to "QSV", "x264" to "CPU").forEach { (k, l) ->
                ChoiceChip(l, draft.encoder == k) { draft = draft.copy(encoder = k) }
            }
        }

        Button(
            onClick = { onApplyConfig(draft) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = CyanAccent)
        ) {
            Text("Aplicar calidad", color = Color.Black, fontWeight = FontWeight.Bold)
        }

        // Sensitivity
        SectionLabel("Sensibilidad Trackpad: ${"%.2f".format(sensitivity)}x")
        Slider(
            value = sensitivity,
            onValueChange = onSensitivityChange,
            valueRange = 0.5f..3.5f,
            colors = SliderDefaults.colors(thumbColor = VioletAccent, activeTrackColor = VioletAccent)
        )

        // HUD toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Mostrar métricas HUD", color = TextPrimary, fontSize = 13.sp)
            Switch(
                checked = showHud,
                onCheckedChange = onShowHudChange,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = CyanAccent)
            )
        }

        // Clipboard sync
        SectionLabel("Portapapeles sincronizado")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onSendClipboard,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, BorderGlass)
            ) {
                Text("Enviar a PC", color = TextPrimary, fontSize = 11.5.sp)
            }
            OutlinedButton(
                onClick = onGetClipboard,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, BorderGlass)
            ) {
                Text("Traer de PC", color = TextPrimary, fontSize = 11.5.sp)
            }
        }

        // Power actions
        SectionLabel("Energía del PC")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            ChoiceChip("Bloquear", false) { onPowerAction("lock") }
            ChoiceChip("Suspender", confirmPower == "sleep") {
                if (confirmPower == "sleep") { onPowerAction("sleep"); confirmPower = null } else confirmPower = "sleep"
            }
            ChoiceChip("Reiniciar", confirmPower == "restart") {
                if (confirmPower == "restart") { onPowerAction("restart"); confirmPower = null } else confirmPower = "restart"
            }
            ChoiceChip("Apagar", confirmPower == "shutdown") {
                if (confirmPower == "shutdown") { onPowerAction("shutdown"); confirmPower = null } else confirmPower = "shutdown"
            }
        }
        if (confirmPower != null) {
            Text("Toca de nuevo '$confirmPower' para confirmar.", color = RedDanger, fontSize = 11.sp)
        }

        Spacer(Modifier.height(6.dp))
        Button(
            onClick = onDisconnect,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = RedDanger.copy(alpha = 0.22f))
        ) {
            Text("Desconectar", color = RedDanger, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) CyanAccent.copy(alpha = 0.2f) else SurfaceCard,
        border = BorderStroke(1.dp, if (selected) CyanAccent else BorderGlass),
        shape = RoundedCornerShape(9.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(label, color = if (selected) CyanAccent else TextPrimary, fontSize = 12.sp)
        }
    }
}
