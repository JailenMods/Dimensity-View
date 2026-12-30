# Dimensity View Protocol (DVP/1)

Protocolo híbrido de ultra baja latencia para red local (LAN / Wi-Fi).

## Puertos

| Canal | Transporte | Puerto | Dirección | Propósito |
| :--- | :--- | :--- | :--- | :--- |
| Discovery | UDP Broadcast | `48620` | Bidireccional | Descubrimiento automático de PCs en la LAN |
| Control | TCP (`TCP_NODELAY`) | `48621` | Bidireccional | Auth, teclado, mouse, atajos, portapapeles, ping, config |
| Video | UDP | Efímero del cliente (negociado en `Auth`) | PC -> Android | Flujo H.264 / HEVC Annex-B fragmentado |
| Audio | UDP | Efímero del cliente (negociado en `Auth`) | PC -> Android | Audio PCM 16-bit estéreo (WASAPI Loopback) |

## 1. Discovery (UDP 48620)
El cliente envía el texto ASCII `DV_DISCOVER` a `255.255.255.255:48620` y a las direcciones broadcast de subred.
El servidor responde con un JSON `HostBeacon`:
```json
{
  "magic": "DV_HOST",
  "version": "1.0.0",
  "name": "MI-PC",
  "ip": "192.168.1.15",
  "tcp_port": 48621,
  "monitors": [...],
  "encoders": ["nvenc", "x264"]
}
```

## 2. Canal de Control (TCP 48621)
Cada mensaje se enmarca con 4 bytes `u32` big-endian de longitud + payload UTF-8 JSON etiquetado (`"type": "..."`).

## 3. Canal de Video (UDP)
Cabecera binaria de **16 bytes** (Big-Endian) + hasta **1380 bytes** de payload (sin fragmentación IP en MTU 1500):

| Offset | Tamaño | Campo | Descripción |
| :--- | :--- | :--- | :--- |
| 0 | 2 | `magic` | `0x44, 0x56` (`"DV"`) |
| 2 | 1 | `flags` | bit 0: `CONFIG` (SPS/PPS/VPS), bit 1: `KEYFRAME` (IDR), bit 2: `HEVC` |
| 3 | 1 | `reserved` | `0` |
| 4 | 4 | `frame_id` | Contador monotónico de unidad de acceso / NALU |
| 8 | 2 | `chunk_idx` | Índice de fragmento (`0..chunk_count-1`) |
| 10 | 2 | `chunk_count` | Total de fragmentos del frame |
| 12 | 2 | `payload_len` | Longitud real del payload en este paquete |
| 14 | 2 | `ts_low_ms` | 16 bits inferiores del timestamp del servidor en ms |

## 4. Canal de Audio (UDP)
Cabecera binaria de **8 bytes** (Big-Endian) + payload PCM 16-bit little-endian:

| Offset | Tamaño | Campo | Descripción |
| :--- | :--- | :--- | :--- |
| 0 | 2 | `magic` | `0x44, 0x41` (`"DA"`) |
| 2 | 2 | `seq` | Secuencia de paquete |
| 4 | 1 | `sample_rate_khz` | Frecuencia en kHz (ej. `48` o `44`) |
| 5 | 1 | `channels` | Canales (`2` estéreo) |
| 6 | 2 | `payload_len` | Bytes de PCM |

## 5. URI de Emparejamiento QR
```text
dv://<IP>:<TCP_PORT>?pin=<PIN6>&name=<HOST_URL_ENCODED>
```
