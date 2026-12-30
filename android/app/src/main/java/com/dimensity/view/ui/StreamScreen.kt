package com.dimensity.view.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardAlt
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.dimensity.view.input.Sc
import com.dimensity.view.model.AppPrefs
import com.dimensity.view.model.AspectMode
import com.dimensity.view.model.ConnectionRequest
import com.dimensity.view.model.MonitorInfo
import com.dimensity.view.model.MouseMode
import com.dimensity.view.model.OrientationPref
import com.dimensity.view.model.StreamConfig
import com.dimensity.view.model.Telemetry
import com.dimensity.view.net.AudioPlayer
import com.dimensity.view.net.ControlClient
import com.dimensity.view.net.VideoReceiver
import com.dimensity.view.ui.theme.BorderGlass
import com.dimensity.view.ui.theme.CyanAccent
import com.dimensity.view.ui.theme.GreenOk
import com.dimensity.view.ui.theme.TextMuted
import com.dimensity.view.ui.theme.TextPrimary
import com.dimensity.view.ui.theme.VioletAccent
import com.dimensity.view.video.VideoDecoder
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign

@Composable
fun StreamScreen(
    request: ConnectionRequest,
    prefs: AppPrefs,
    onExit: (String?) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val density = LocalDensity.current
    val softKb = LocalSoftwareKeyboardController.current

    var connecting by remember { mutableStateOf(true) }
    var hostName by remember { mutableStateOf(request.hostName) }
    var monitors by remember { mutableStateOf<List<MonitorInfo>>(emptyList()) }
    var activeConfig by remember { mutableStateOf(request.initialConfig) }
    var telemetry by remember { mutableStateOf(Telemetry(codec = request.initialConfig.codec)) }

    var videoEnabled by remember { mutableStateOf(!request.controlOnly) }
    var audioEnabled by remember { mutableStateOf(false) }
    var mouseMode by remember { mutableStateOf(prefs.mouseMode) }
    var aspectMode by remember { mutableStateOf(prefs.aspectMode) }
    var orientationPref by remember { mutableStateOf(OrientationPref.AUTO) }
    var sensitivity by remember { mutableFloatStateOf(prefs.sensitivity) }
    var showHud by remember { mutableStateOf(prefs.showHud) }

    var showPillExpanded by remember { mutableStateOf(true) }
    var showPcKeyboard by remember { mutableStateOf(false) }
    var showShortcuts by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var nativeImeActive by remember { mutableStateOf(false) }
    var nativeImeText by remember { mutableStateOf(" ") }
    val imeFocus = remember { FocusRequester() }

    // Zoom & pan state
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }

    val decodedCounter = remember { AtomicInteger(0) }
    var clientRef by remember { mutableStateOf<ControlClient?>(null) }

    val decoder = remember {
        VideoDecoder(
            onDecodedFrame = { decodedCounter.incrementAndGet() },
            onRequestKeyframe = { clientRef?.requestKeyframe() }
        )
    }
    val audioPlayer = remember { AudioPlayer() }
    val videoReceiver = remember {
        VideoReceiver(
            onFrame = { data, isCfg, isKf, isHevc ->
                decoder.submitFrame(data, isCfg, isKf, isHevc)
            },
            onRequestKeyframe = { clientRef?.requestKeyframe() },
            onLossUpdate = { loss ->
                mainHandler.post { telemetry = telemetry.copy(packetLossPct = loss) }
            }
        )
    }

    // Apply orientation preference
    LaunchedEffect(orientationPref) {
        activity?.requestedOrientation = when (orientationPref) {
            OrientationPref.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            OrientationPref.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationPref.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    // Decode FPS ticker
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            val count = decodedCounter.getAndSet(0)
            telemetry = telemetry.copy(decodeFps = count.toFloat())
        }
    }

    // Connection lifecycle + Low-Latency WifiLock
    DisposableEffect(request) {
        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        val wifiLock = runCatching {
            wifiMgr?.createWifiLock(lockMode, "DimensityView:LowLatency")?.apply { acquire() }
        }.getOrNull()

        videoReceiver.start()
        audioPlayer.start()

        val client = ControlClient(
            onStats = { st ->
    mainHandler.post {
        telemetry = telemetry.copy(
            encodeFps = st.encodeFps,
            bitrateKbps = st.bitrateKbps,
            encoderName = st.encoderName,
            codec = st.codec,
            width = st.width,
            height = st.height
        )
        if ((st.codec == "hevc" || st.codec == "h264") && st.width >= 320 && st.height >= 240) {
            decoder.updateStreamParams(st.width, st.height, st.codec == "hevc", activeConfig.fps)
        }
    }
},
onPong = { rtt ->
    mainHandler.post { telemetry = telemetry.copy(rttMs = rtt) }
},
            onClipboard = { txt ->
                activity?.runOnUiThread {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Dimensity PC", txt))
                    Toast.makeText(context, "Portapapeles copiado desde el PC", Toast.LENGTH_SHORT).show()
                }
            },
            onDisconnected = { reason ->
                activity?.runOnUiThread { onExit(reason) }
            }
        )
        clientRef = client

        client.connect(
            ip = request.ip,
            port = request.port,
            pin = request.pin,
            udpVideoPort = videoReceiver.localPort,
            udpAudioPort = audioPlayer.localPort
        ) { resp ->
            activity?.runOnUiThread {
                if (!resp.ok) {
                    onExit("Acceso denegado: ${resp.reason}")
                } else {
                    hostName = resp.hostName
                    monitors = resp.monitors
                    connecting = false
                    // Apply requested initial profile & video/audio toggle
                    client.updateConfig(request.initialConfig)
                    client.setStreamControl(videoEnabled = !request.controlOnly, audioEnabled = false)
                }
            }
        }

        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            client.close()
            videoReceiver.stop()
            audioPlayer.stop()
            decoder.release()
            runCatching { wifiLock?.release() }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds()
    ) {
        val screenW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val screenH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val vidW = telemetry.width.toFloat().coerceAtLeast(1f)
        val vidH = telemetry.height.toFloat().coerceAtLeast(1f)
        val vidAspect = vidW / vidH
        val screenAspect = screenW / screenH

        val effectiveAspect = when (aspectMode) {
            AspectMode.AUTO -> if (screenW > screenH && (screenAspect / vidAspect) <= 1.25f) AspectMode.FILL else AspectMode.FIT
            else -> aspectMode
        }

        val (baseW, baseH) = when (effectiveAspect) {
            AspectMode.STRETCH -> screenW to screenH
            AspectMode.FILL -> {
                if (screenAspect > vidAspect) screenW to (screenW / vidAspect)
                else (screenH * vidAspect) to screenH
            }
            else -> { // FIT
                if (screenAspect > vidAspect) (screenH * vidAspect) to screenH
                else screenW to (screenW / vidAspect)
            }
        }

        val renderW = baseW * zoom
        val renderH = baseH * zoom
        val maxPanX = ((renderW - screenW) / 2f).coerceAtLeast(0f)
        val maxPanY = ((renderH - screenH) / 2f).coerceAtLeast(0f)
        val clampedPanX = panX.coerceIn(-maxPanX, maxPanX)
        val clampedPanY = panY.coerceIn(-maxPanY, maxPanY)

        if (videoEnabled) {
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                decoder.attachSurface(holder.surface, activeConfig.fps)
                                clientRef?.requestKeyframe()
                            }
                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                decoder.attachSurface(null, activeConfig.fps)
                            }
                        })
                    }
                },
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(with(density) { renderW.toDp() }, with(density) { renderH.toDp() })
                    .offset { IntOffset(clampedPanX.roundToInt(), clampedPanY.roundToInt()) }
            )
        } else {
            // Control-only precision trackpad surface
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF070A12)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Mouse, contentDescription = null, tint = CyanAccent.copy(alpha = 0.25f), modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("MODO SOLO CONTROL", color = CyanAccent.copy(alpha = 0.55f), fontWeight = FontWeight.Bold, letterSpacing = 2.sp, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("1 toque: Izq • 2 toques: Der • 2 dedos: Scroll • 3 toques: Medio", color = TextMuted.copy(alpha = 0.55f), fontSize = 11.5.sp)
                }
            }
        }

        // Hidden BasicTextField to bridge native Android IME (accents, ñ, emojis)
        if (nativeImeActive) {
            BasicTextField(
                value = nativeImeText,
                onValueChange = { newVal ->
                    if (newVal.length < nativeImeText.length) {
                        clientRef?.sendKey(Sc.BACKSPACE, false, true)
                        clientRef?.sendKey(Sc.BACKSPACE, false, false)
                    } else if (newVal.length > nativeImeText.length) {
                        val added = newVal.substring(nativeImeText.length)
                        if (added == "\n") {
                            clientRef?.sendKey(Sc.ENTER, false, true)
                            clientRef?.sendKey(Sc.ENTER, false, false)
                        } else {
                            clientRef?.sendText(added)
                        }
                    }
                    nativeImeText = " "
                },
                textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
                modifier = Modifier
                    .size(1.dp)
                    .focusRequester(imeFocus)
            )
            LaunchedEffect(Unit) {
                imeFocus.requestFocus()
                softKb?.show()
            }
        }

        // Touch / Gesture Capture Layer
        val effectiveMouseMode = if (!videoEnabled) MouseMode.TRACKPAD else mouseMode
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(effectiveMouseMode, sensitivity, renderW, renderH, clampedPanX, clampedPanY) {
                    var remX = 0f
                    var remY = 0f
                    var scrollRemX = 0f
                    var scrollRemY = 0f
                    var lastTapTime = 0L

                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downTime = System.currentTimeMillis()
                        var maxPointers = 1
                        var totalDist = 0f
                        var isDraggingLeft = false
                        var prevCentroid = firstDown.position
                        var prevSpan = 0f

                        // Double-tap-and-hold initiates drag-and-drop in trackpad mode
                        if (effectiveMouseMode == MouseMode.TRACKPAD && downTime - lastTapTime < 230L) {
                            isDraggingLeft = true
                            clientRef?.mouseButton(0, true)
                        } else if (effectiveMouseMode == MouseMode.DIRECT) {
                            val left = (screenW - renderW) / 2f + clampedPanX
                            val top = (screenH - renderH) / 2f + clampedPanY
                            val nx = ((firstDown.position.x - left) / renderW).coerceIn(0f, 1f)
                            val ny = ((firstDown.position.y - top) / renderH).coerceIn(0f, 1f)
                            clientRef?.mouseMoveAbs(nx, ny)
                        }

                        var rightClickFired = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val active = event.changes.filter { it.pressed }
                            if (active.isEmpty()) break
                            if (active.size > maxPointers) maxPointers = active.size

                            if (active.size == 1 && maxPointers == 1) {
                                val p = active[0].position
                                val prev = active[0].previousPosition
                                val dx = p.x - prev.x
                                val dy = p.y - prev.y
                                totalDist += hypot(dx, dy)

                                if (effectiveMouseMode == MouseMode.TRACKPAD) {
                                    // Smooth pointer acceleration curve
                                    val speed = hypot(dx, dy)
                                    val accel = (1f + (speed / 28f).pow(1.25f) * 0.45f).coerceAtMost(2.8f)
                                    remX += dx * sensitivity * accel
                                    remY += dy * sensitivity * accel
                                    val ix = remX.toInt()
                                    val iy = remY.toInt()
                                    if (ix != 0 || iy != 0) {
                                        remX -= ix
                                        remY -= iy
                                        clientRef?.mouseMoveRel(ix, iy)
                                    }
                                } else {
                                    val elapsed = System.currentTimeMillis() - downTime
                                    if (!rightClickFired && totalDist < 12f && elapsed > 430L) {
                                        rightClickFired = true
                                        clientRef?.mouseClick(1)
                                    } else if (totalDist >= 8f) {
                                        val left = (screenW - renderW) / 2f + clampedPanX
                                        val top = (screenH - renderH) / 2f + clampedPanY
                                        val nx = ((p.x - left) / renderW).coerceIn(0f, 1f)
                                        val ny = ((p.y - top) / renderH).coerceIn(0f, 1f)
                                        if (!isDraggingLeft && !rightClickFired) {
                                            isDraggingLeft = true
                                            clientRef?.mouseButton(0, true)
                                        }
                                        clientRef?.mouseMoveAbs(nx, ny)
                                    }
                                }
                                active[0].consume()
                            } else if (active.size == 2) {
                                if (isDraggingLeft) {
                                    isDraggingLeft = false
                                    clientRef?.mouseButton(0, false)
                                }
                                val p1 = active[0].position
                                val p2 = active[1].position
                                val cx = (p1.x + p2.x) / 2f
                                val cy = (p1.y + p2.y) / 2f
                                val span = hypot(p2.x - p1.x, p2.y - p1.y)

                                if (prevSpan > 0f) {
                                    val cdx = cx - prevCentroid.x
                                    val cdy = cy - prevCentroid.y
                                    totalDist += hypot(cdx, cdy)
                                    if (effectiveMouseMode == MouseMode.DIRECT) {
                                        val scaleFactor = (span / prevSpan).coerceIn(0.8f, 1.25f)
                                        zoom = (zoom * scaleFactor).coerceIn(1f, 4f)
                                        panX += cdx
                                        panY += cdy
                                        if (zoom <= 1.01f) { panX = 0f; panY = 0f }
                                    } else {
                                        // 2-finger smooth scroll in trackpad mode
                                        scrollRemX += cdx * 2.2f
                                        scrollRemY += cdy * 2.8f
                                        val sx = (scrollRemX / 12f).toInt() * 18
                                        val sy = (scrollRemY / 12f).toInt() * 24
                                        if (sx != 0 || sy != 0) {
                                            scrollRemX -= (sx / 18f) * 12f
                                            scrollRemY -= (sy / 24f) * 12f
                                            clientRef?.mouseWheel(sx, sy)
                                        }
                                    }
                                }
                                prevCentroid = androidx.compose.ui.geometry.Offset(cx, cy)
                                prevSpan = span
                                active.forEach { it.consume() }
                            }
                        }

                        val elapsed = System.currentTimeMillis() - downTime
                        if (isDraggingLeft) {
                            clientRef?.mouseButton(0, false)
                        } else if (!rightClickFired && elapsed < 240L && totalDist < 16f) {
                            when (maxPointers) {
                                1 -> {
                                    clientRef?.mouseClick(0)
                                    lastTapTime = System.currentTimeMillis()
                                }
                                2 -> clientRef?.mouseClick(1)
                                3 -> clientRef?.mouseClick(2)
                            }
                        }
                    }
                }
        )

        // Dedicated bottom mouse buttons bar in Control-Only mode
        if (!videoEnabled && !showPcKeyboard && !showShortcuts) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TrackpadButton("Clic Izq", Modifier.weight(1.4f)) { clientRef?.mouseClick(0) }
                TrackpadButton("Medio", Modifier.weight(0.8f)) { clientRef?.mouseClick(2) }
                TrackpadButton("Clic Der", Modifier.weight(1.4f)) { clientRef?.mouseClick(1) }
            }
        }

        // Telemetry HUD (top-left)
        if (showHud && !connecting) {
            Surface(
                color = Color(0x9906080F),
                border = BorderStroke(1.dp, BorderGlass),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(10.dp)
            ) {
                val fpsTxt = if (videoEnabled) "${telemetry.decodeFps.roundToInt()} FPS" else "CTRL"
                val mbpsTxt = if (videoEnabled) " • ${"%.1f".format(telemetry.bitrateKbps / 1000f)}M" else ""
                val codecTxt = if (videoEnabled) " • ${telemetry.codec.uppercase()}" else ""
                Text(
                    text = "$fpsTxt$mbpsTxt • ${telemetry.rttMs}ms$codecTxt",
                    color = GreenOk,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        // Floating quick control pill (top-right)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(10.dp)
                .background(Color(0xCC0A0F1E), RoundedCornerShape(999.dp)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showPillExpanded) {
                PillIcon(
                    icon = if (mouseMode == MouseMode.TRACKPAD) Icons.Rounded.Mouse else Icons.Rounded.TouchApp,
                    active = true,
                    desc = "Modo ratón"
                ) {
                    mouseMode = if (mouseMode == MouseMode.TRACKPAD) MouseMode.DIRECT else MouseMode.TRACKPAD
                    prefs.mouseMode = mouseMode
                    Toast.makeText(context, "Mouse: ${mouseMode.label}", Toast.LENGTH_SHORT).show()
                }
                PillIcon(
                    icon = Icons.Rounded.KeyboardAlt,
                    active = showPcKeyboard,
                    desc = "Teclado PC"
                ) {
                    showPcKeyboard = !showPcKeyboard
                    if (showPcKeyboard) { showShortcuts = false; nativeImeActive = false; softKb?.hide() }
                }
                PillIcon(
                    icon = Icons.Rounded.Keyboard,
                    active = nativeImeActive,
                    desc = "Teclado Android"
                ) {
                    nativeImeActive = !nativeImeActive
                    if (nativeImeActive) { showPcKeyboard = false; showShortcuts = false } else softKb?.hide()
                }
                PillIcon(
                    icon = Icons.Rounded.Bolt,
                    active = showShortcuts,
                    desc = "Atajos"
                ) {
                    showShortcuts = !showShortcuts
                    if (showShortcuts) { showPcKeyboard = false; nativeImeActive = false; softKb?.hide() }
                }
                PillIcon(
                    icon = if (videoEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                    active = videoEnabled,
                    desc = "Video / Solo control"
                ) {
                    videoEnabled = !videoEnabled
                    clientRef?.setStreamControl(videoEnabled, audioEnabled)
                }
                PillIcon(
                    icon = if (audioEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                    active = audioEnabled,
                    desc = "Audio"
                ) {
                    audioEnabled = !audioEnabled
                    audioPlayer.muted = !audioEnabled
                    clientRef?.setStreamControl(videoEnabled, audioEnabled)
                }
                PillIcon(
                    icon = Icons.Rounded.Settings,
                    active = showSettings,
                    desc = "Ajustes"
                ) {
                    showSettings = !showSettings
                }
            }
            IconButton(
                onClick = { showPillExpanded = !showPillExpanded },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = "Barra", tint = CyanAccent, modifier = Modifier.size(19.dp))
            }
        }

        // Full PC Keyboard Overlay
        if (showPcKeyboard) {
            KeyboardOverlay(
                onKeyEvent = { sc, ext, down -> clientRef?.sendKey(sc, ext, down) },
                onClose = { showPcKeyboard = false },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        // Shortcuts Drawer
        if (showShortcuts) {
            ShortcutsPanel(
                onRunShortcut = { sc ->
                    if (sc.mediaVk != null) clientRef?.sendMediaKey(sc.mediaVk)
                    else clientRef?.sendCombo(sc.keys)
                },
                onClose = { showShortcuts = false },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        // Settings Drawer
        if (showSettings) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .clickable { showSettings = false }
            )
            SettingsDrawer(
                hostName = hostName,
                monitors = monitors,
                config = activeConfig,
                aspectMode = aspectMode,
                orientationPref = orientationPref,
                sensitivity = sensitivity,
                showHud = showHud,
                onAspectChange = { aspectMode = it; prefs.aspectMode = it; zoom = 1f; panX = 0f; panY = 0f },
                onOrientationChange = { orientationPref = it },
                onSensitivityChange = { sensitivity = it; prefs.sensitivity = it },
                onShowHudChange = { showHud = it; prefs.showHud = it },
                onApplyConfig = { newCfg ->
                    activeConfig = newCfg
                    clientRef?.updateConfig(newCfg)
                    Toast.makeText(context, "Aplicando calidad...", Toast.LENGTH_SHORT).show()
                },
                onResetZoom = { zoom = 1f; panX = 0f; panY = 0f },
                onSendClipboard = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val txt = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    if (txt.isNotEmpty()) {
                        clientRef?.setClipboard(txt)
                        Toast.makeText(context, "Enviado al portapapeles del PC", Toast.LENGTH_SHORT).show()
                    }
                },
                onGetClipboard = { clientRef?.getClipboard() },
                onPowerAction = { action -> clientRef?.powerAction(action) },
                onDisconnect = { onExit(null) },
                onClose = { showSettings = false },
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }

        // Connecting Overlay
        if (connecting) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xDD06080F)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = CyanAccent)
                    Spacer(Modifier.height(14.dp))
                    Text("Conectando a ${request.hostName}...", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("${request.ip}:${request.port}", color = TextMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun PillIcon(icon: ImageVector, active: Boolean, desc: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (active) CyanAccent else TextMuted,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun TrackpadButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        color = Color(0xFF141B2D),
        border = BorderStroke(1.dp, BorderGlass),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .height(54.dp)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
    }
}
