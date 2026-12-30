use crate::protocol::build_audio_header;
use crate::state::AppState;
use cpal::traits::{DeviceTrait, HostTrait, StreamTrait};
use cpal::SampleFormat;
use std::net::{SocketAddr, UdpSocket};
use std::sync::{Arc, Mutex};
use std::time::Duration;

const AUDIO_CHUNK_BYTES: usize = 960; // 240 stereo frames @ 48kHz = 5ms low latency

pub fn spawn_audio_worker(state: AppState) {
    // Dedicated OS thread so WASAPI COM initialization never collides with Tauri/winit UI thread
    std::thread::spawn(move || {
        let udp = match UdpSocket::bind("0.0.0.0:0") {
            Ok(s) => Arc::new(s),
            Err(e) => {
                state.log(format!("[ERROR] UDP audio bind falló: {}", e));
                return;
            }
        };

        loop {
            let (target, enabled) = {
                let s = state.0.lock().unwrap();
                (s.audio_target, s.audio_enabled)
            };

            let (Some(target_addr), true) = (target, enabled) else {
                std::thread::sleep(Duration::from_millis(120));
                continue;
            };

            if let Err(e) = run_loopback_session(&state, udp.clone(), target_addr) {
                state.log(format!("[WARN] Audio loopback pausado: {}", e));
                std::thread::sleep(Duration::from_secs(2));
            }
        }
    });
}

fn run_loopback_session(
    state: &AppState,
    udp: Arc<UdpSocket>,
    target: SocketAddr,
) -> Result<(), String> {
    let host = cpal::default_host();
    let device = host
        .default_output_device()
        .ok_or_else(|| "Sin dispositivo de salida de audio".to_string())?;
    let default_cfg = device
        .default_output_config()
        .map_err(|e| format!("Config audio: {}", e))?;

    let sample_rate = default_cfg.sample_rate().0;
    let sr_khz = (sample_rate / 1000).clamp(8, 192) as u8;
    let in_channels = default_cfg.channels() as usize;
    let sample_format = default_cfg.sample_format();
    let cfg: cpal::StreamConfig = default_cfg.into();

    let pcm_buf: Arc<Mutex<(Vec<u8>, u16)>> =
        Arc::new(Mutex::new((Vec::with_capacity(AUDIO_CHUNK_BYTES * 2), 0u16)));
    let err_fn = |err| eprintln!("WASAPI loopback error: {}", err);

    let push_samples = {
        let udp = udp.clone();
        let pcm_buf = pcm_buf.clone();
        move |stereo_i16: &[(i16, i16)]| {
            let Ok(mut guard) = pcm_buf.lock() else {
                return;
            };
            let (ref mut buf, ref mut seq) = *guard;
            for &(l, r) in stereo_i16 {
                buf.extend_from_slice(&l.to_le_bytes());
                buf.extend_from_slice(&r.to_le_bytes());
                if buf.len() >= AUDIO_CHUNK_BYTES {
                    let hdr = build_audio_header(*seq, sr_khz, 2, AUDIO_CHUNK_BYTES as u16);
                    let mut pkt = [0u8; 8 + AUDIO_CHUNK_BYTES];
                    pkt[..8].copy_from_slice(&hdr);
                    pkt[8..].copy_from_slice(&buf[..AUDIO_CHUNK_BYTES]);
                    let _ = udp.send_to(&pkt, target);
                    *seq = seq.wrapping_add(1);
                    buf.drain(..AUDIO_CHUNK_BYTES);
                }
            }
        }
    };

    let stream = match sample_format {
        SampleFormat::F32 => {
            let push = push_samples;
            device.build_input_stream(
                &cfg,
                move |data: &[f32], _| {
                    let mut out = Vec::with_capacity(data.len() / in_channels.max(1));
                    for frame in data.chunks_exact(in_channels.max(1)) {
                        let l = (frame[0].clamp(-1.0, 1.0) * 32767.0) as i16;
                        let r_f = if in_channels >= 2 { frame[1] } else { frame[0] };
                        let r = (r_f.clamp(-1.0, 1.0) * 32767.0) as i16;
                        out.push((l, r));
                    }
                    push(&out);
                },
                err_fn,
                None,
            )
        }
        SampleFormat::I16 => {
            let push = push_samples;
            device.build_input_stream(
                &cfg,
                move |data: &[i16], _| {
                    let mut out = Vec::with_capacity(data.len() / in_channels.max(1));
                    for frame in data.chunks_exact(in_channels.max(1)) {
                        let l = frame[0];
                        let r = if in_channels >= 2 { frame[1] } else { frame[0] };
                        out.push((l, r));
                    }
                    push(&out);
                },
                err_fn,
                None,
            )
        }
        SampleFormat::U16 => {
            let push = push_samples;
            device.build_input_stream(
                &cfg,
                move |data: &[u16], _| {
                    let mut out = Vec::with_capacity(data.len() / in_channels.max(1));
                    for frame in data.chunks_exact(in_channels.max(1)) {
                        let l = (frame[0] as i32 - 32768) as i16;
                        let r = if in_channels >= 2 {
                            (frame[1] as i32 - 32768) as i16
                        } else {
                            l
                        };
                        out.push((l, r));
                    }
                    push(&out);
                },
                err_fn,
                None,
            )
        }
        _ => return Err("Formato de audio no soportado".to_string()),
    }
    .map_err(|e| format!("build_input_stream: {}", e))?;

    stream.play().map_err(|e| format!("play: {}", e))?;
    state.log(format!("[AUDIO] Loopback activo ({} Hz, {} ch -> estéreo PCM)", sample_rate, in_channels));

    loop {
        let keep = {
            let s = state.0.lock().unwrap();
            s.audio_enabled && s.audio_target == Some(target)
        };
        if !keep {
            break;
        }
        std::thread::sleep(Duration::from_millis(80));
    }
    drop(stream);
    Ok(())
}
