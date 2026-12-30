# Dimensity View

Escritorio remoto inalámbrico de **ultra baja latencia** para red local (**Windows -> Android**), construido con **Rust + Tauri v2** en PC y **Kotlin + Jetpack Compose + MediaCodec** en Android.

## Características principales

- **Video de ultra baja latencia (H.264 / HEVC):** Captura **DXGI Desktop Duplication (`ddagrab`)** directa en GPU (zero-copy en resolución nativa) con detección automática y fallback: **NVIDIA NVENC -> AMD AMF -> Intel QSV -> CPU (x264/x265)** y respaldo `gdigrab`.
- **Audio del sistema en tiempo real:** Captura WASAPI Loopback (`cpal`) en hilo dedicado enviada como PCM 16-bit de baja latencia directo a `AudioTrack` (`PERFORMANCE_MODE_LOW_LATENCY`).
- **Optimizado para pantallas modernas (ej. Galaxy S25 / 120Hz OLED):**
  - Ajuste de relación de aspecto **Auto / Ajustar (Fit) / Rellenar (Fill) / Estirar (Stretch)** + **Zoom con pellizco (1x–4x) y paneo**.
  - `Surface.setFrameRate()` para sincronizar pantallas LTPO de 120Hz con el stream (30/60/90/100/120 FPS).
  - Decodificación por hardware con `KEY_LOW_LATENCY`, `KEY_PRIORITY = 0` y extensión Qualcomm Snapdragon (`vendor.qti-ext-dec-low-latency.enable`).
  - `WifiLock (WIFI_MODE_FULL_LOW_LATENCY)` para evitar micro-tirones por ahorro de energía Wi-Fi.
- **Control total:**
  - **Doble modo de ratón:** *Trackpad* (1 toque izq, 2 toques der, 3 toques medio, doble toque y arrastrar, scroll 2 dedos H/V, curva de aceleración) y *Táctil directo* (absoluto multi-monitor exacto).
  - **Modo "Solo control":** Detiene el envío de video en el PC y convierte toda la pantalla del celular en un trackpad de precisión para ahorrar batería cuando miras el monitor o TV.
  - **Teclado completo de PC:** `Esc`, `F1–F12`, flechas, navegación y modificadores **pegajosos (*sticky keys*)** (`Ctrl`, `Alt`, `Shift`, `Win`) con estado armado (1 toque) y bloqueado (doble toque), inyectados mediante *scan codes* de hardware (`SendInput`).
  - **Teclado nativo Android:** Inyección Unicode (`KEYEVENTF_UNICODE`) para acentos, `ñ` y emojis.
  - **Panel de atajos:** Perfiles *Escritorio*, *Multimedia* y *Gaming / Dev*.
- **Conexión rápida y segura:** Descubrimiento automático LAN (UDP 48620), **emparejamiento por código QR** o IP manual, protegido con **PIN de 6 dígitos** regenerable.
- **Extras incluidos:** Selector de monitor, portapapeles sincronizado, telemetría HUD (FPS reales, ping RTT, bitrate, codec/encoder, pérdida de paquetes), acciones de energía (Bloquear, Suspender, Reiniciar, Apagar) y minimizado a la bandeja del sistema en Windows.

---

## Requisitos

### Windows (Servidor)
1. [Rust](https://rustup.rs/) (estable, MSVC)
2. [Node.js LTS](https://nodejs.org/) (o `cargo install tauri-cli`)
3. **FFmpeg** (en el `PATH` o junto al `.exe` en `server/src-tauri/`):
   ```powershell
   winget install Gyan.FFmpeg
   ```
   *(Cierra y vuelve a abrir PowerShell después de instalar FFmpeg para refrescar el `PATH`).*

### Android (Cliente)
1. **Android Studio** (con SDK 35 instalado)
2. Dispositivo Android **10 o superior (API 29+)** conectado a la misma red Wi-Fi.

---

## Puesta en marcha rápida

### 1. Abrir puertos en el Firewall de Windows (una sola vez)
Ejecuta PowerShell como **Administrador** en la carpeta raíz del proyecto:
```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass
.\setup-firewall.ps1
```

### 2. Ejecutar el servidor de Windows
```powershell
cd server
npm install
npm run tauri dev
```
*(Para compilar el instalador `.exe`/`.msi` optimizado: `npm run tauri build`).*

### 3. Compilar e instalar la app Android
1. Abre la carpeta `android/` en **Android Studio**.
2. Espera a que Gradle sincronice las dependencias (descargará el wrapper automáticamente).
3. Conecta tu celular con **Depuración USB** (o Depuración inalámbrica) y pulsa **Run**.
4. En la app, toca tu PC detectado (o pulsa **Escanear QR**) y listo.

---

## Licencia
MIT — libre para uso personal, modificación y distribución.
