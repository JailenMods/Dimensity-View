package com.dimensity.view.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dimensity.view.model.AppPrefs
import com.dimensity.view.model.ConnectionRequest
import com.dimensity.view.model.HostInfo
import com.dimensity.view.model.QUICK_PROFILES
import com.dimensity.view.model.QuickProfile
import com.dimensity.view.model.StreamConfig
import com.dimensity.view.net.LanDiscovery
import com.dimensity.view.ui.theme.BgDark
import com.dimensity.view.ui.theme.BorderGlass
import com.dimensity.view.ui.theme.CyanAccent
import com.dimensity.view.ui.theme.GreenOk
import com.dimensity.view.ui.theme.SurfaceCard
import com.dimensity.view.ui.theme.TextMuted
import com.dimensity.view.ui.theme.TextPrimary
import com.dimensity.view.ui.theme.VioletAccent
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

@Composable
fun HomeScreen(
    prefs: AppPrefs,
    errorMessage: String?,
    onConnect: (ConnectionRequest) -> Unit
) {
    val context = LocalContext.current
    val discoveredHosts by remember { LanDiscovery.discoverHosts() }.collectAsState(initial = emptyList())

    var ip by remember { mutableStateOf(prefs.lastIp) }
    var port by remember { mutableStateOf(prefs.lastPort.toString()) }
    var pin by remember { mutableStateOf(prefs.lastPin) }
    var selectedProfile by remember {
        mutableStateOf(QUICK_PROFILES.find { it.id == prefs.selectedProfileId } ?: QUICK_PROFILES[0])
    }

    fun launchConnection(targetIp: String, targetPort: Int, targetPin: String, name: String) {
        val cleanIp = targetIp.trim()
        if (cleanIp.isEmpty()) {
            Toast.makeText(context, "Ingresa la IP del PC o escanea el QR", Toast.LENGTH_SHORT).show()
            return
        }
        prefs.lastIp = cleanIp
        prefs.lastPort = targetPort
        prefs.lastPin = targetPin.trim()
        prefs.selectedProfileId = selectedProfile.id
        onConnect(
            ConnectionRequest(
                ip = cleanIp,
                port = targetPort,
                pin = targetPin.trim(),
                hostName = name.ifEmpty { cleanIp },
                initialConfig = StreamConfig(
                    monitorIndex = 0,
                    width = selectedProfile.width,
                    height = selectedProfile.height,
                    fps = selectedProfile.fps,
                    bitrateMbps = selectedProfile.bitrateMbps,
                    codec = selectedProfile.codec,
                    encoder = "auto",
                    drawCursor = true
                ),
                controlOnly = selectedProfile.controlOnly
            )
        )
    }

    fun startQrScan() {
        val scanner = GmsBarcodeScanning.getClient(context)
        scanner.startScan()
            .addOnSuccessListener { barcode ->
                val raw = barcode.rawValue ?: return@addOnSuccessListener
                if (raw.startsWith("dv://")) {
                    val uri = Uri.parse(raw)
                    val qIp = uri.host ?: ""
                    val qPort = if (uri.port > 0) uri.port else 48621
                    val qPin = uri.getQueryParameter("pin") ?: ""
                    val qName = uri.getQueryParameter("name") ?: qIp
                    ip = qIp
                    port = qPort.toString()
                    pin = qPin
                    launchConnection(qIp, qPort, qPin, qName)
                } else {
                    Toast.makeText(context, "QR no válido para Dimensity View", Toast.LENGTH_SHORT).show()
                }
            }
            .addOnFailureListener {
                Toast.makeText(context, "Escáner no disponible. Usa detección LAN o IP manual.", Toast.LENGTH_SHORT).show()
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0A1022), BgDark, Color(0xFF090714)))
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Brush.linearGradient(listOf(CyanAccent, VioletAccent))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Wifi, contentDescription = null, tint = Color.White)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Dimensity View", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text("Escritorio remoto LAN • Ultra baja latencia", fontSize = 12.sp, color = TextMuted)
                        }
                    }
                    OutlinedButton(
                        onClick = { startQrScan() },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = "QR", tint = CyanAccent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("QR", color = CyanAccent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                item {
                    Surface(
                        color = Color(0x33F43F5E),
                        border = BorderStroke(1.dp, Color(0x88F43F5E)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage,
                            color = Color(0xFFFDA4AF),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Quick profiles
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Perfil de transmisión", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(QUICK_PROFILES) { prof ->
                            ProfileChip(
                                profile = prof,
                                selected = prof.id == selectedProfile.id,
                                onClick = { selectedProfile = prof }
                            )
                        }
                    }
                }
            }

            // Discovered PCs
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Equipos en tu Wi-Fi", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 2.dp,
                        color = CyanAccent
                    )
                }
            }

            if (discoveredHosts.isEmpty()) {
                item {
                    Surface(
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, BorderGlass),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Buscando PCs con Dimensity View...", color = TextMuted, fontSize = 13.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Asegúrate de estar en la misma red Wi-Fi y haber ejecutado setup-firewall.ps1",
                                color = TextMuted.copy(alpha = 0.7f),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            } else {
                items(discoveredHosts, key = { it.ip }) { host ->
                    HostCard(
                        host = host,
                        onClick = {
                            ip = host.ip
                            port = host.tcpPort.toString()
                            launchConnection(host.ip, host.tcpPort, pin, host.name)
                        }
                    )
                }
            }

            // Manual connection
            item {
                Surface(
                    color = SurfaceCard,
                    border = BorderStroke(1.dp, BorderGlass),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Conexión manual / PIN", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        val tfColors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanAccent,
                            unfocusedBorderColor = BorderGlass,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedLabelColor = CyanAccent,
                            unfocusedLabelColor = TextMuted
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = ip,
                                onValueChange = { ip = it },
                                label = { Text("IP del PC (ej. 192.168.1.15)") },
                                singleLine = true,
                                colors = tfColors,
                                modifier = Modifier.weight(2f)
                            )
                            OutlinedTextField(
                                value = port,
                                onValueChange = { port = it.filter { c -> c.isDigit() } },
                                label = { Text("Puerto") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = tfColors,
                                modifier = Modifier.weight(0.95f)
                            )
                        }
                        OutlinedTextField(
                            value = pin,
                            onValueChange = { if (it.length <= 6) pin = it.filter { c -> c.isDigit() } },
                            label = { Text("PIN de 6 dígitos (déjalo vacío si está libre)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = tfColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { launchConnection(ip, port.toIntOrNull() ?: 48621, pin, ip) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CyanAccent)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black)
                            Spacer(Modifier.width(6.dp))
                            Text("Conectar", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileChip(profile: QuickProfile, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) CyanAccent.copy(alpha = 0.16f) else SurfaceCard,
        border = BorderStroke(1.dp, if (selected) CyanAccent else BorderGlass),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                profile.label,
                color = if (selected) CyanAccent else TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Text(profile.subtitle, color = TextMuted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun HostCard(host: HostInfo, onClick: () -> Unit) {
    Surface(
        color = SurfaceCard,
        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(GreenOk.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Computer, contentDescription = null, tint = GreenOk)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(host.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                val enc = host.encoders.joinToString("/").uppercase().ifEmpty { "CPU" }
                val mons = if (host.monitors.size == 1) "1 monitor" else "${host.monitors.size} monitores"
                Text("${host.ip} • $mons • $enc", fontSize = 12.sp, color = TextMuted)
            }
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Conectar", tint = CyanAccent)
        }
    }
}
