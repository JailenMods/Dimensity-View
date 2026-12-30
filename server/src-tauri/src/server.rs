use crate::input::{self, InputTracker};
use crate::monitors::list_monitors;
use crate::protocol::{ClientMessage, ServerMessage, CONTROL_PORT};
use crate::state::{AppState, ConnectedClient};
use std::net::SocketAddr;
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::{TcpListener, TcpStream};

pub async fn run_control_server(state: AppState) {
    let listener = match TcpListener::bind(format!("0.0.0.0:{}", CONTROL_PORT)).await {
        Ok(l) => l,
        Err(e) => {
            state.log(format!("[ERROR] No se pudo abrir TCP {}: {}", CONTROL_PORT, e));
            return;
        }
    };
    state.log(format!("[NET] Servidor de control escuchando en TCP {}", CONTROL_PORT));

    loop {
        match listener.accept().await {
            Ok((stream, peer)) => {
                let _ = stream.set_nodelay(true);
                let st = state.clone();
                tokio::spawn(async move {
                    handle_client(stream, peer, st).await;
                });
            }
            Err(_) => {
                tokio::time::sleep(std::time::Duration::from_millis(50)).await;
            }
        }
    }
}

async fn write_msg(writer: &mut tokio::net::tcp::OwnedWriteHalf, msg: &ServerMessage) -> bool {
    let Ok(bytes) = serde_json::to_vec(msg) else {
        return false;
    };
    let len = (bytes.len() as u32).to_be_bytes();
    if writer.write_all(&len).await.is_err() {
        return false;
    }
    writer.write_all(&bytes).await.is_ok()
}

async fn read_msg(reader: &mut tokio::net::tcp::OwnedReadHalf) -> Option<ClientMessage> {
    let mut len_buf = [0u8; 4];
    reader.read_exact(&mut len_buf).await.ok()?;
    let len = u32::from_be_bytes(len_buf) as usize;
    if len == 0 || len > 4 * 1024 * 1024 {
        return None;
    }
    let mut payload = vec![0u8; len];
    reader.read_exact(&mut payload).await.ok()?;
    serde_json::from_slice(&payload).ok()
}

async fn handle_client(stream: TcpStream, peer: SocketAddr, state: AppState) {
    let (mut reader, mut writer) = stream.into_split();

    // First packet must be Auth
    let Some(ClientMessage::Auth {
        pin,
        device_name,
        udp_video_port,
        udp_audio_port,
    }) = read_msg(&mut reader).await
    else {
        return;
    };

    let fresh_monitors = list_monitors();
    let (ok, reason, encoders, active_cfg, my_disc_gen) = {
        let mut s = state.0.lock().unwrap();
        s.monitors = fresh_monitors.clone();
        if s.require_pin && pin.trim() != s.pin {
            (false, "PIN incorrecto".to_string(), s.available_encoders.clone(), s.config.clone(), s.disconnect_generation)
        } else {
            s.disconnect_generation += 1;
            let gen = s.disconnect_generation;
            let v_addr = SocketAddr::new(peer.ip(), udp_video_port);
            let a_addr = SocketAddr::new(peer.ip(), udp_audio_port);
            s.video_target = if udp_video_port > 0 { Some(v_addr) } else { None };
            s.audio_target = if udp_audio_port > 0 { Some(a_addr) } else { None };
            s.video_enabled = udp_video_port > 0;
            s.audio_enabled = false; // Client enables audio via StreamControl or stays muted until ready
            s.client = Some(ConnectedClient {
                device_name: device_name.clone(),
                ip: peer.ip().to_string(),
                video_enabled: s.video_enabled,
                audio_enabled: s.audio_enabled,
                connected_since: "Ahora".to_string(),
            });
            s.config_generation += 1;
            (true, "OK".to_string(), s.available_encoders.clone(), s.config.clone(), gen)
        }
    };

    let auth_resp = ServerMessage::AuthResult {
        ok,
        reason: reason.clone(),
        host_name: AppState::get_host_name(),
        monitors: fresh_monitors,
        encoders,
        active_config: active_cfg,
    };
    if !write_msg(&mut writer, &auth_resp).await || !ok {
        if !ok {
            state.log(format!("[AUTH] Rechazado {} ({}): {}", device_name, peer.ip(), reason));
        }
        return;
    }

    state.log(format!("[AUTH] Conectado '{}' desde {}", device_name, peer.ip()));

    let mut tracker = InputTracker::default();
    let mut stats_interval = tokio::time::interval(std::time::Duration::from_secs(1));

    loop {
        tokio::select! {
            _ = stats_interval.tick() => {
                let (disconnected, stats, mon) = {
                    let s = state.0.lock().unwrap();
                    let m = s.monitors.iter().find(|m| m.index == s.config.monitor_index)
                        .cloned().unwrap_or_else(|| s.monitors[0].clone());
                    (s.disconnect_generation != my_disc_gen, s.stats.clone(), m)
                };
                if disconnected {
                    break;
                }
                let (w, h) = parse_res(&stats.active_resolution).unwrap_or((mon.width, mon.height));
                let msg = ServerMessage::Stats {
                    encode_fps: stats.encode_fps,
                    bitrate_kbps: stats.bitrate_kbps,
                    encoder_name: stats.active_encoder,
                    codec: stats.active_codec,
                    width: w,
                    height: h,
                };
                if !write_msg(&mut writer, &msg).await {
                    break;
                }
            }
            maybe_msg = read_msg(&mut reader) => {
                let Some(msg) = maybe_msg else {
                    break;
                };
                match msg {
                    ClientMessage::MouseMoveRel { dx, dy } => {
                        input::send_mouse_rel(dx, dy);
                    }
                    ClientMessage::MouseMoveAbs { x, y } => {
                        let mon = {
                            let s = state.0.lock().unwrap();
                            s.monitors.iter().find(|m| m.index == s.config.monitor_index)
                                .cloned().unwrap_or_else(|| s.monitors[0].clone())
                        };
                        input::send_mouse_abs(x, y, &mon);
                    }
                    ClientMessage::MouseButton { button, down } => {
                        tracker.track_button(button, down);
                        input::send_mouse_button(button, down);
                    }
                    ClientMessage::MouseWheel { dx, dy } => {
                        input::send_mouse_wheel(dx, dy);
                    }
                    ClientMessage::Key { scancode, extended, down } => {
                        tracker.track_key(scancode, extended, down);
                        input::send_key(scancode, extended, down);
                    }
                    ClientMessage::Text { text } => {
                        input::send_unicode_text(&text);
                    }
                    ClientMessage::MediaKey { vk } => {
                        input::send_media_vk(vk);
                    }
                    ClientMessage::Combo { keys } => {
                        tokio::task::spawn_blocking(move || input::send_combo(&keys));
                    }
                    ClientMessage::StreamControl { video_enabled, audio_enabled } => {
                        let mut s = state.0.lock().unwrap();
                        if s.disconnect_generation == my_disc_gen {
                            let v_en = video_enabled && s.video_target.is_some();
                            let a_en = audio_enabled && s.audio_target.is_some();
                            s.video_enabled = v_en;
                            s.audio_enabled = a_en;
                            if let Some(ref mut c) = s.client {
                                c.video_enabled = v_en;
                                c.audio_enabled = a_en;
                            }
                        }
                    }
                    ClientMessage::UpdateConfig { config } => {
                        let (out_w, out_h, enc_name) = {
                            let mut s = state.0.lock().unwrap();
                            s.config = config.clone();
                            s.config_generation += 1;
                            let m = s.monitors.iter().find(|m| m.index == config.monitor_index)
                                .cloned().unwrap_or_else(|| s.monitors[0].clone());
                            let w = if config.width >= 320 { config.width & !1 } else { m.width & !1 };
                            let h = if config.height >= 240 { config.height & !1 } else { m.height & !1 };
                            (w, h, s.stats.active_encoder.clone())
                        };
                        let resp = ServerMessage::ConfigApplied {
                            config,
                            width: out_w,
                            height: out_h,
                            encoder_name: enc_name,
                        };
                        let _ = write_msg(&mut writer, &resp).await;
                    }
                    ClientMessage::ClipboardSet { text } => {
                        if let Ok(mut cb) = arboard::Clipboard::new() {
                            let _ = cb.set_text(text);
                        }
                    }
                    ClientMessage::ClipboardGet => {
                        let text = arboard::Clipboard::new()
                            .and_then(|mut cb| cb.get_text())
                            .unwrap_or_default();
                        let _ = write_msg(&mut writer, &ServerMessage::ClipboardData { text }).await;
                    }
                    ClientMessage::RequestKeyframe => {
                        if let Ok(mut s) = state.0.lock() {
                            s.keyframe_request_generation += 1;
                        }
                    }
                    ClientMessage::Ping { ts_ms } => {
                        let _ = write_msg(&mut writer, &ServerMessage::Pong { ts_ms }).await;
                    }
                    ClientMessage::PowerAction { action } => {
                        state.log(format!("[POWER] Acción solicitada: {}", action));
                        input::execute_power_action(&action);
                    }
                    ClientMessage::Auth { .. } => {}
                }
            }
        }
    }

    tracker.release_all();
    {
        let mut s = state.0.lock().unwrap();
        if s.disconnect_generation == my_disc_gen {
            s.client = None;
            s.video_target = None;
            s.audio_target = None;
            s.video_enabled = false;
            s.audio_enabled = false;
        }
    }
    state.log(format!("[AUTH] Desconectado '{}'", device_name));
}

fn parse_res(res: &str) -> Option<(u32, u32)> {
    let mut parts = res.split('x');
    let w = parts.next()?.parse().ok()?;
    let h = parts.next()?.parse().ok()?;
    Some((w, h))
}
