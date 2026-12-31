# Dimensity View

**Ultra-low latency** wireless remote desktop for local networks (**Windows → Android**), built with **Rust + Tauri v2** on PC and **Kotlin + Jetpack Compose + MediaCodec** on Android.

---

<a href="https://ko-fi.com/J7H12DIWX6" target="_blank"><img height="36" src="https://storage.ko-fi.com/cdn/kofi6.png?v=6" alt="Buy me a coffee on Ko-fi" /></a>

☕ [**Buy me a coffee**](https://ko-fi.com/jailenm)

---

## Key Features

- **Ultra-low-latency video (H.264 / HEVC):** Direct **DXGI Desktop Duplication (`ddagrab`)** capture on the GPU (zero-copy at native resolution) with automatic detection and fallback: **NVIDIA NVENC -> AMD AMF -> Intel QSV -> CPU (x264/x265)** and `gdigrab` support.
- **Real-time system audio:** WASAPI Loopback (`cpal`) capture on a dedicated thread, sent as low-latency 16-bit PCM directly to `AudioTrack` (`PERFORMANCE_MODE_LOW_LATENCY`).
- **Optimized for modern displays (e.g., Galaxy S25 / 120Hz OLED):**
  - Aspect ratio adjustment: **Auto / Fit / Fill / Stretch** + **pinch-to-zoom (1x–4x) and pan**.
  - `Surface.setFrameRate()` to synchronize 120Hz LTPO displays with the stream (30/60/90/100/120 FPS).
  - Hardware decoding with `KEY_LOW_LATENCY`, `KEY_PRIORITY = 0`, and the Qualcomm Snapdragon extension (`vendor.qti-ext-dec-low-latency.enable`).
  - `WifiLock (WIFI_MODE_FULL_LOW_LATENCY)` to prevent micro-stuttering caused by Wi-Fi power-saving modes.
- **Full control:**
  - **Dual mouse modes:** *Trackpad* (1-tap left, 2-tap right, 3-tap middle, double-tap and drag, 2-finger H/V scroll, acceleration curve) and *Direct Touch* (absolute, precise multi-monitor support).
  - **“Control Only” mode:** Stops video output to the PC and turns the entire phone screen into a precision trackpad to save battery life when you’re looking at a monitor or TV.
  - **Full PC keyboard:** `Esc`, `F1–F12`, arrow keys, navigation keys, and **sticky keys** (`Ctrl`, `Alt`, `Shift`, `Win`) with enabled (single tap) and disabled (double tap) states, injected via hardware *scan codes* (`SendInput`).
  - **Native Android keyboard:** Unicode injection (`KEYEVENTF_UNICODE`) for accents, `ñ`, and emojis.
  - **Shortcut panel:** *Desktop*, *Multimedia*, and *Gaming / Dev* profiles.
- **Fast and secure connection:** Automatic LAN discovery (UDP 48620), **QR code pairing**, or manual IP, protected by a regenerable **6-digit PIN**.
- **Included Extras:** Monitor selector, synchronized clipboard, HUD telemetry (actual FPS, RTT ping, bitrate, codec/encoder, packet loss), power actions (Lock, Sleep, Restart, Shut Down), and minimize to the system tray on Windows.

---

## Requirements

### Windows (Server)
1. [Rust](https://rustup.rs/) (stable, MSVC)
2. [Node.js LTS](https://nodejs.org/) (or `cargo install tauri-cli`)
3. **FFmpeg** (in the `PATH` or next to the `.exe` in `server/src-tauri/`):
   ```powershell
   winget install Gyan.FFmpeg
   ```
   *(Close and reopen PowerShell after installing FFmpeg to refresh the `PATH`).*

### Android (Client)
1. **Android Studio** (with SDK 35 installed)
2. An Android device running **Android 10 or higher (API 29+)** connected to the same Wi-Fi network.

---

## Quick Start

```Powershell
$ff = where.exe ffmpeg | Select-Object -First 1
# Si abres el exe compilado directo:
Copy-Item -Path $ff -Destination "where your .exe is""
```

Please note that `dimensity-view.exe` and `ffmpeg.exe must` be in the same folder


### 1. Open Ports in the Windows Firewall (one-time setup)
Run PowerShell as **Administrator** in the project’s root folder:
```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass
.\setup-firewall.ps1
```

### 2. Run the Windows server
```powershell
cd server
npm install
npm run tauri dev
```
*(To build the optimized `.exe`/`.msi` installer: `npm run tauri build`).*

### 3. Build and install the Android app
1. Open the `android/` folder in **Android Studio**.
2. Wait for Gradle to sync the dependencies (it will download the wrapper automatically).
3. Connect your phone via **USB Debugging** (or Wireless Debugging) and click **Run**.
4. In the app, tap your detected PC (or tap **Scan QR**) and you’re done.

---

