use crate::protocol::{
    build_video_header, MonitorInfo, StreamConfig, FLAG_CONFIG, FLAG_HEVC, FLAG_KEYFRAME,
    VIDEO_MTU_PAYLOAD,
};
use crate::state::AppState;
use std::io::Read;
use std::net::{SocketAddr, UdpSocket};
use std::path::PathBuf;
use std::process::{Command, Stdio};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

#[cfg(windows)]
use std::os::windows::process::CommandExt;
#[cfg(windows)]
const CREATE_NO_WINDOW: u32 = 0x08000000;

pub fn detect_ffmpeg() -> (Option<String>, Vec<String>) {
    let mut candidates: Vec<PathBuf> = Vec::new();
    if let Ok(exe) = std::env::current_exe() {
        if let Some(dir) = exe.parent() {
            candidates.push(dir.join("ffmpeg.exe"));
            candidates.push(dir.join("binaries").join("ffmpeg.exe"));
        }
    }
    candidates.push(PathBuf::from("ffmpeg"));

    let mut found: Option<String> = None;
    for c in candidates {
        let mut cmd = Command::new(&c);
        cmd.arg("-version")
            .stdout(Stdio::null())
            .stderr(Stdio::null());
        #[cfg(windows)]
        cmd.creation_flags(CREATE_NO_WINDOW);
        if cmd.status().map(|s| s.success()).unwrap_or(false) {
            found = Some(c.to_string_lossy().to_string());
            break;
        }
    }

    let Some(ref path) = found else {
        return (None, vec![]);
    };

    let mut cmd = Command::new(path);
    cmd.args(["-hide_banner", "-encoders"]);
    #[cfg(windows)]
    cmd.creation_flags(CREATE_NO_WINDOW);
    let out = cmd.output().ok();
    let text = out
        .map(|o| String::from_utf8_lossy(&o.stdout).to_string())
        .unwrap_or_default();

    let mut encoders = Vec::new();
    if text.contains("h264_nvenc") || text.contains("hevc_nvenc") {
        encoders.push("nvenc".to_string());
    }
    if text.contains("h264_amf") || text.contains("hevc_amf") {
        encoders.push("amf".to_string());
    }
    if text.contains("h264_qsv") || text.contains("hevc_qsv") {
        encoders.push("qsv".to_string());
    }
    if text.contains("libx264") || text.contains("libx265") {
        encoders.push("x264".to_string());
    }
    if encoders.is_empty() {
        encoders.push("x264".to_string());
    }
    (found, encoders)
}

#[derive(Clone, Debug)]
struct PipelineCandidate {
    label: String,
    capture: &'static str, // "ddagrab" or "gdigrab"
    family: &'static str,  // "nvenc", "amf", "qsv", "cpu"
    is_hevc: bool,
}

fn build_candidates(config: &StreamConfig, available: &[String]) -> Vec<PipelineCandidate> {
    let want_hevc = config.codec.eq_ignore_ascii_case("hevc");
    let has = |name: &str| available.iter().any(|e| e == name);
    let mut order: Vec<&'static str> = Vec::new();

    match config.encoder.as_str() {
        "nvenc" => order.push("nvenc"),
        "amf" => order.push("amf"),
        "qsv" => order.push("qsv"),
        "x264" | "cpu" => order.push("cpu"),
        _ => {
            if has("nvenc") {
                order.push("nvenc");
            }
            if has("amf") {
                order.push("amf");
            }
            if has("qsv") {
                order.push("qsv");
            }
            order.push("cpu");
        }
    }
    // Always append CPU as ultimate safety net
    if !order.contains(&"cpu") {
        order.push("cpu");
    }

    let mut list = Vec::new();
    for fam in order {
        // CPU x265 is too slow for real-time 60fps; force H.264 on CPU fallback
        let hevc = if fam == "cpu" { false } else { want_hevc };
        let codec_tag = if hevc { "HEVC" } else { "H.264" };
        let fam_tag = match fam {
            "nvenc" => "NVENC",
            "amf" => "AMF",
            "qsv" => "QSV",
            _ => "CPU x264",
        };
        list.push(PipelineCandidate {
            label: format!("{} ({} • DXGI)", fam_tag, codec_tag),
            capture: "ddagrab",
            family: fam,
            is_hevc: hevc,
        });
        list.push(PipelineCandidate {
            label: format!("{} ({} • GDI)", fam_tag, codec_tag),
            capture: "gdigrab",
            family: fam,
            is_hevc: hevc,
        });
    }
    list
}

fn build_ffmpeg_args(
    cand: &PipelineCandidate,
    cfg: &StreamConfig,
    mon: &MonitorInfo,
) -> (Vec<String>, u32, u32) {
    let fps = cfg.fps.clamp(15, 120);
    let bitrate = cfg.bitrate_mbps.clamp(2, 80);
    let bufsize = (bitrate / 2).max(2);
    let out_w = if cfg.width >= 320 { cfg.width & !1 } else { mon.width & !1 };
    let out_h = if cfg.height >= 240 { cfg.height & !1 } else { mon.height & !1 };
    let needs_scale = out_w != (mon.width & !1) || out_h != (mon.height & !1);
    let dm = if cfg.draw_cursor { "1" } else { "0" };

    let mut args: Vec<String> = vec![
        "-hide_banner".into(),
        "-loglevel".into(),
        "error".into(),
        "-fflags".into(),
        "nobuffer".into(),
        "-flags".into(),
        "low_delay".into(),
    ];

    let mut use_zero_copy_d3d11 = false;
    if cand.capture == "ddagrab" {
        if cand.family == "nvenc" && !needs_scale {
            args.extend(["-init_hw_device".into(), "d3d11va".into()]);
            args.extend([
                "-filter_complex".into(),
                format!(
                    "ddagrab=output_idx={}:framerate={}:draw_mouse={}",
                    mon.index, fps, dm
                ),
            ]);
            use_zero_copy_d3d11 = true;
        } else {
            let scale_part = if needs_scale {
                format!(",scale={}:{}:flags=fast_bilinear", out_w, out_h)
            } else {
                String::new()
            };
            args.extend([
                "-filter_complex".into(),
                format!(
                    "ddagrab=output_idx={}:framerate={}:draw_mouse={},hwdownload,format=bgra{},format=nv12",
                    mon.index, fps, dm, scale_part
                ),
            ]);
        }
    } else {
        // gdigrab fallback (works on Optimus laptops & restricted sessions)
        args.extend([
            "-f".into(),
            "gdigrab".into(),
            "-framerate".into(),
            fps.to_string(),
            "-draw_mouse".into(),
            dm.into(),
            "-offset_x".into(),
            mon.left.to_string(),
            "-offset_y".into(),
            mon.top.to_string(),
            "-video_size".into(),
            format!("{}x{}", mon.width, mon.height),
            "-i".into(),
            "desktop".into(),
        ]);
        if needs_scale {
            args.extend([
                "-vf".into(),
                format!("scale={}:{}:flags=fast_bilinear,format=nv12", out_w, out_h),
            ]);
        } else if cand.family == "cpu" {
            args.extend(["-vf".into(), "format=yuv420p".into()]);
        } else {
            args.extend(["-vf".into(), "format=nv12".into()]);
        }
    }

    let gop = fps.to_string(); // 1 keyframe/sec -> fast LAN packet-loss recovery

    match cand.family {
        "nvenc" => {
            let enc = if cand.is_hevc { "hevc_nvenc" } else { "h264_nvenc" };
            args.extend([
                "-c:v".into(),
                enc.into(),
                "-preset".into(),
                "p1".into(),
                "-tune".into(),
                "ull".into(),
                "-rc".into(),
                "cbr".into(),
                "-b:v".into(),
                format!("{}M", bitrate),
                "-maxrate".into(),
                format!("{}M", bitrate),
                "-bufsize".into(),
                format!("{}M", bufsize),
                "-bf".into(),
                "0".into(),
                "-g".into(),
                gop,
                "-zerolatency".into(),
                "1".into(),
                "-forced-idr".into(),
                "1".into(),
                "-delay".into(),
                "0".into(),
                "-no-scenecut".into(),
                "1".into(),
                "-aud".into(),
                "1".into(),
            ]);
            if !use_zero_copy_d3d11 && cand.capture == "ddagrab" {
                // already converted to nv12 in filter_complex
            }
        }
        "amf" => {
            let enc = if cand.is_hevc { "hevc_amf" } else { "h264_amf" };
            args.extend([
                "-c:v".into(),
                enc.into(),
                "-usage".into(),
                "ultralowlatency".into(),
                "-quality".into(),
                "speed".into(),
                "-rc".into(),
                "cbr".into(),
                "-b:v".into(),
                format!("{}M", bitrate),
                "-maxrate".into(),
                format!("{}M", bitrate),
                "-bufsize".into(),
                format!("{}M", bufsize),
                "-g".into(),
                gop,
                "-bf".into(),
                "0".into(),
            ]);
        }
        "qsv" => {
            let enc = if cand.is_hevc { "hevc_qsv" } else { "h264_qsv" };
            args.extend([
                "-c:v".into(),
                enc.into(),
                "-preset".into(),
                "veryfast".into(),
                "-low_power".into(),
                "1".into(),
                "-b:v".into(),
                format!("{}M", bitrate),
                "-maxrate".into(),
                format!("{}M", bitrate),
                "-bufsize".into(),
                format!("{}M", bufsize),
                "-g".into(),
                gop,
                "-bf".into(),
                "0".into(),
            ]);
        }
        _ => {
            args.extend([
                "-c:v".into(),
                "libx264".into(),
                "-preset".into(),
                "ultrafast".into(),
                "-tune".into(),
                "zerolatency".into(),
                "-pix_fmt".into(),
                "yuv420p".into(),
                "-b:v".into(),
                format!("{}M", bitrate),
                "-maxrate".into(),
                format!("{}M", bitrate),
                "-bufsize".into(),
                format!("{}M", bufsize),
                "-g".into(),
                gop,
                "-bf".into(),
                "0".into(),
                "-x264-params".into(),
                format!("keyint={}:min-keyint={}:scenecut=0:repeat-headers=1", fps, fps),
            ]);
        }
    }

    let fmt = if cand.is_hevc { "hevc" } else { "h264" };
    args.extend(["-f".into(), fmt.into(), "pipe:1".into()]);
    (args, out_w, out_h)
}

pub fn spawn_video_worker(state: AppState) {
    std::thread::spawn(move || {
        let udp = match UdpSocket::bind("0.0.0.0:0") {
            Ok(s) => s,
            Err(e) => {
                state.log(format!("[ERROR] UDP video bind falló: {}", e));
                return;
            }
        };
        let mut frame_id: u32 = 1;
        let mut packets_sent: u64 = 0;

        loop {
            let (target, enabled, ffmpeg_path, cfg, mon, available, cfg_gen) = {
                let s = state.0.lock().unwrap();
                let mon = s
                    .monitors
                    .iter()
                    .find(|m| m.index == s.config.monitor_index)
                    .cloned()
                    .unwrap_or_else(|| s.monitors[0].clone());
                (
                    s.video_target,
                    s.video_enabled,
                    s.ffmpeg_path.clone(),
                    s.config.clone(),
                    mon,
                    s.available_encoders.clone(),
                    s.config_generation,
                )
            };

            let (Some(target_addr), true, Some(ff_path)) = (target, enabled, ffmpeg_path) else {
                {
                    let mut s = state.0.lock().unwrap();
                    if s.stats.active_encoder != "Inactivo" {
                        s.stats.encode_fps = 0.0;
                        s.stats.bitrate_kbps = 0;
                        s.stats.active_encoder = "Inactivo".to_string();
                    }
                }
                std::thread::sleep(Duration::from_millis(80));
                continue;
            };

            let candidates = build_candidates(&cfg, &available);
            let mut restarted_due_to_config = false;

            for cand in candidates {
                // Re-check before trying next candidate
                {
                    let s = state.0.lock().unwrap();
                    if !s.video_enabled || s.video_target != Some(target_addr) || s.config_generation != cfg_gen {
                        restarted_due_to_config = true;
                        break;
                    }
                }

                let (args, out_w, out_h) = build_ffmpeg_args(&cand, &cfg, &mon);
                state.log(format!("[VIDEO] Iniciando {} {}x{}@{}fps", cand.label, out_w, out_h, cfg.fps));

                let mut cmd = Command::new(&ff_path);
                cmd.args(&args)
                    .stdin(Stdio::null())
                    .stdout(Stdio::piped())
                    .stderr(Stdio::piped());
                #[cfg(windows)]
                cmd.creation_flags(CREATE_NO_WINDOW);

                let Ok(mut child) = cmd.spawn() else {
                    continue;
                };

                let Some(mut stdout) = child.stdout.take() else {
                    let _ = child.kill();
                    continue;
                };

                {
                    let mut s = state.0.lock().unwrap();
                    s.stats.active_encoder = cand.label.clone();
                    s.stats.active_codec = if cand.is_hevc { "hevc".into() } else { "h264".into() };
                    s.stats.active_resolution = format!("{}x{}", out_w, out_h);
                }

                let mut buf = Vec::<u8>::with_capacity(512 * 1024);
                let mut read_tmp = [0u8; 65536];
                let mut cached_config: Vec<u8> = Vec::new();
                let mut bytes_total: u64 = 0;
                let mut stat_bytes: u64 = 0;
                let mut stat_frames: u32 = 0;
                let mut last_stat = Instant::now();
                let mut last_kf_gen = state.0.lock().unwrap().keyframe_request_generation;

                // Watchdog thread kills ffmpeg promptly when stream stops or config changes
                let watch_state = state.clone();
                let child_id = child.id();
                let (stop_tx, stop_rx) = std::sync::mpsc::channel::<()>();
                std::thread::spawn(move || loop {
                    if stop_rx.try_recv().is_ok() {
                        break;
                    }
                    let should_stop = {
                        let s = watch_state.0.lock().unwrap();
                        !s.video_enabled
                            || s.video_target != Some(target_addr)
                            || s.config_generation != cfg_gen
                    };
                    if should_stop {
                        kill_pid(child_id);
                        break;
                    }
                    std::thread::sleep(Duration::from_millis(40));
                });

                loop {
                    match stdout.read(&mut read_tmp) {
                        Ok(0) | Err(_) => break,
                        Ok(n) => {
                            bytes_total += n as u64;
                            buf.extend_from_slice(&read_tmp[..n]);

                            // Check if client requested a keyframe -> re-send cached SPS/PPS/VPS right away
                            let kf_gen = state.0.lock().unwrap().keyframe_request_generation;
                            if kf_gen != last_kf_gen {
                                last_kf_gen = kf_gen;
                                if !cached_config.is_empty() {
                                    let mut flags = FLAG_CONFIG;
                                    if cand.is_hevc {
                                        flags |= FLAG_HEVC;
                                    }
                                    packets_sent += send_nalu_udp(
                                        &udp,
                                        target_addr,
                                        &cached_config,
                                        flags,
                                        frame_id,
                                    );
                                    frame_id = frame_id.wrapping_add(1);
                                }
                            }

                            // Extract complete Annex-B NAL units
                            while let Some(nalu) = pop_next_nalu(&mut buf) {
                                let (is_cfg, is_idr, skip) = classify_nalu(&nalu, cand.is_hevc);
                                if skip {
                                    continue;
                                }
                                if is_cfg {
                                    if cached_config.len() > 2048 {
                                        cached_config.clear();
                                    }
                                    cached_config.extend_from_slice(&[0, 0, 0, 1]);
                                    cached_config.extend_from_slice(&nalu);

                                    let mut flags = FLAG_CONFIG;
                                    if cand.is_hevc {
                                        flags |= FLAG_HEVC;
                                    }
                                    let mut with_sc = Vec::with_capacity(nalu.len() + 4);
                                    with_sc.extend_from_slice(&[0, 0, 0, 1]);
                                    with_sc.extend_from_slice(&nalu);
                                    // Send config twice for UDP resilience
                                    packets_sent += send_nalu_udp(&udp, target_addr, &with_sc, flags, frame_id);
                                    packets_sent += send_nalu_udp(&udp, target_addr, &with_sc, flags, frame_id);
                                    frame_id = frame_id.wrapping_add(1);
                                    continue;
                                }

                                // On every IDR, prepend cached config NALUs so late/lossy clients recover immediately
                                if is_idr && !cached_config.is_empty() {
                                    let mut cflags = FLAG_CONFIG;
                                    if cand.is_hevc {
                                        cflags |= FLAG_HEVC;
                                    }
                                    packets_sent += send_nalu_udp(&udp, target_addr, &cached_config, cflags, frame_id);
                                    frame_id = frame_id.wrapping_add(1);
                                    // Reset cache right after IDR emission if another config block arrives next
                                    if cached_config.len() > 512 {
                                        cached_config.clear();
                                    }
                                }

                                let mut flags = 0u8;
                                if is_idr {
                                    flags |= FLAG_KEYFRAME;
                                }
                                if cand.is_hevc {
                                    flags |= FLAG_HEVC;
                                }
                                let mut with_sc = Vec::with_capacity(nalu.len() + 4);
                                with_sc.extend_from_slice(&[0, 0, 0, 1]);
                                with_sc.extend_from_slice(&nalu);

                                packets_sent += send_nalu_udp(&udp, target_addr, &with_sc, flags, frame_id);
                                frame_id = frame_id.wrapping_add(1);
                                stat_bytes += with_sc.len() as u64;
                                stat_frames += 1;

                                if last_stat.elapsed() >= Duration::from_secs(1) {
                                    let dt = last_stat.elapsed().as_secs_f32().max(0.001);
                                    let fps_val = stat_frames as f32 / dt;
                                    let kbps = ((stat_bytes as f32 * 8.0) / (dt * 1000.0)) as u32;
                                    if let Ok(mut s) = state.0.lock() {
                                        s.stats.encode_fps = (fps_val * 10.0).round() / 10.0;
                                        s.stats.bitrate_kbps = kbps;
                                        s.stats.packets_sent = packets_sent;
                                    }
                                    stat_bytes = 0;
                                    stat_frames = 0;
                                    last_stat = Instant::now();
                                }
                            }
                        }
                    }
                }

                let _ = stop_tx.send(());
                let _ = child.kill();
                let _ = child.wait();

                // If stream stayed active and produced frames, stop iterating fallbacks
                let still_wanted = {
                    let s = state.0.lock().unwrap();
                    s.video_enabled
                        && s.video_target == Some(target_addr)
                        && s.config_generation == cfg_gen
                };
                if !still_wanted {
                    restarted_due_to_config = true;
                    break;
                }
                if bytes_total > 8192 {
                    state.log(format!("[WARN] {} se detuvo tras transmitir. Reiniciando...", cand.label));
                    break;
                } else {
                    if let Some(mut se) = child.stderr.take() {
                        let mut err_str = String::new();
                        let _ = se.read_to_string(&mut err_str);
                        let first = err_str.lines().next().unwrap_or("error desconocido");
                        state.log(format!("[WARN] {} falló ({}). Probando respaldo...", cand.label, first));
                    }
                }
            }

            if !restarted_due_to_config {
                std::thread::sleep(Duration::from_millis(500));
            }
        }
    });
}

#[cfg(windows)]
fn kill_pid(pid: u32) {
    let _ = Command::new("taskkill")
        .args(["/F", "/PID", &pid.to_string()])
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .creation_flags(CREATE_NO_WINDOW)
        .status();
}

#[cfg(not(windows))]
fn kill_pid(_pid: u32) {}

fn find_start_code(data: &[u8], from: usize) -> Option<(usize, usize)> {
    let mut i = from;
    while i + 3 < data.len() {
        if data[i] == 0 && data[i + 1] == 0 {
            if data[i + 2] == 1 {
                return Some((i, 3));
            }
            if data[i + 2] == 0 && data[i + 3] == 1 {
                return Some((i, 4));
            }
        }
        i += 1;
    }
    None
}

fn pop_next_nalu(buf: &mut Vec<u8>) -> Option<Vec<u8>> {
    let (start_pos, start_len) = find_start_code(buf, 0)?;
    if start_pos > 0 {
        buf.drain(..start_pos);
        return pop_next_nalu(buf);
    }
    let (next_pos, _) = find_start_code(buf, start_len)?;
    let nalu = buf[start_len..next_pos].to_vec();
    buf.drain(..next_pos);
    Some(nalu)
}

/// Returns (is_config, is_keyframe, skip)
fn classify_nalu(nalu: &[u8], is_hevc: bool) -> (bool, bool, bool) {
    let Some(&h) = nalu.first() else {
        return (false, false, true);
    };
    if is_hevc {
        let t = (h >> 1) & 0x3F;
        match t {
            32 | 33 | 34 => (true, false, false), // VPS, SPS, PPS
            19 | 20 | 21 => (false, true, false), // IDR_W_RADL, IDR_N_LP, CRA
            35 | 39 | 40 => (false, false, true), // AUD, SEI
            _ => (false, false, false),
        }
    } else {
        let t = h & 0x1F;
        match t {
            7 | 8 => (true, false, false),  // SPS, PPS
            5 => (false, true, false),      // IDR
            6 | 9 => (false, false, true),  // SEI, AUD
            _ => (false, false, false),
        }
    }
}

fn now_low_ms() -> u16 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| (d.as_millis() & 0xFFFF) as u16)
        .unwrap_or(0)
}

fn send_nalu_udp(udp: &UdpSocket, target: SocketAddr, data: &[u8], flags: u8, frame_id: u32) -> u64 {
    if data.is_empty() {
        return 0;
    }
    let chunk_count = ((data.len() + VIDEO_MTU_PAYLOAD - 1) / VIDEO_MTU_PAYLOAD) as u16;
    let ts = now_low_ms();
    let mut pkt = [0u8; 16 + VIDEO_MTU_PAYLOAD];
    let mut sent = 0u64;

    for (idx, chunk) in data.chunks(VIDEO_MTU_PAYLOAD).enumerate() {
        let hdr = build_video_header(flags, frame_id, idx as u16, chunk_count, chunk.len() as u16, ts);
        pkt[..16].copy_from_slice(&hdr);
        pkt[16..16 + chunk.len()].copy_from_slice(chunk);
        if udp.send_to(&pkt[..16 + chunk.len()], target).is_ok() {
            sent += 1;
        }
    }
    sent
}
