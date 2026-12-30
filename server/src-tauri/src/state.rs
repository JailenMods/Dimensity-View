use crate::monitors::list_monitors;
use crate::protocol::{MonitorInfo, StreamConfig, CONTROL_PORT};
use rand::Rng;
use serde::{Deserialize, Serialize};
use std::collections::VecDeque;
use std::net::SocketAddr;
use std::sync::{Arc, Mutex};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ConnectedClient {
    pub device_name: String,
    pub ip: String,
    pub video_enabled: bool,
    pub audio_enabled: bool,
    pub connected_since: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LiveStats {
    pub encode_fps: f32,
    pub bitrate_kbps: u32,
    pub active_encoder: String,
    pub active_codec: String,
    pub active_resolution: String,
    pub packets_sent: u64,
}

impl Default for LiveStats {
    fn default() -> Self {
        Self {
            encode_fps: 0.0,
            bitrate_kbps: 0,
            active_encoder: "Inactivo".to_string(),
            active_codec: "-".to_string(),
            active_resolution: "-".to_string(),
            packets_sent: 0,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DashboardSnapshot {
    pub host_name: String,
    pub local_ip: String,
    pub tcp_port: u16,
    pub pin: String,
    pub require_pin: bool,
    pub qr_svg: String,
    pub qr_uri: String,
    pub ffmpeg_found: bool,
    pub ffmpeg_path: String,
    pub available_encoders: Vec<String>,
    pub monitors: Vec<MonitorInfo>,
    pub config: StreamConfig,
    pub client: Option<ConnectedClient>,
    pub stats: LiveStats,
    pub logs: Vec<String>,
}

pub struct InnerState {
    pub pin: String,
    pub require_pin: bool,
    pub config: StreamConfig,
    pub monitors: Vec<MonitorInfo>,
    pub ffmpeg_path: Option<String>,
    pub available_encoders: Vec<String>,
    pub client: Option<ConnectedClient>,
    pub video_target: Option<SocketAddr>,
    pub audio_target: Option<SocketAddr>,
    pub video_enabled: bool,
    pub audio_enabled: bool,
    pub stats: LiveStats,
    pub logs: VecDeque<String>,
    pub config_generation: u64,
    pub disconnect_generation: u64,
    pub keyframe_request_generation: u64,
}

#[derive(Clone)]
pub struct AppState(pub Arc<Mutex<InnerState>>);

impl AppState {
    pub fn new(ffmpeg_path: Option<String>, available_encoders: Vec<String>) -> Self {
        let monitors = list_monitors();
        let mut logs = VecDeque::with_capacity(64);
        logs.push_back(format!(
            "[INFO] Dimensity View listo. {} monitor(es) detectado(s).",
            monitors.len()
        ));
        if let Some(ref p) = ffmpeg_path {
            logs.push_back(format!(
                "[OK] FFmpeg detectado ({}). Encoders: {}",
                p,
                available_encoders.join(", ")
            ));
        } else {
            logs.push_back(
                "[WARN] FFmpeg no encontrado. Instala con: winget install Gyan.FFmpeg".to_string(),
            );
        }

        let inner = InnerState {
            pin: generate_pin(),
            require_pin: true,
            config: StreamConfig::default(),
            monitors,
            ffmpeg_path,
            available_encoders,
            client: None,
            video_target: None,
            audio_target: None,
            video_enabled: false,
            audio_enabled: false,
            stats: LiveStats::default(),
            logs,
            config_generation: 0,
            disconnect_generation: 0,
            keyframe_request_generation: 0,
        };
        Self(Arc::new(Mutex::new(inner)))
    }

    pub fn log(&self, msg: impl Into<String>) {
        if let Ok(mut s) = self.0.lock() {
            if s.logs.len() >= 80 {
                s.logs.pop_front();
            }
            s.logs.push_back(msg.into());
        }
    }

    pub fn get_local_ip() -> String {
        local_ip_address::local_ip()
            .map(|ip| ip.to_string())
            .unwrap_or_else(|_| "127.0.0.1".to_string())
    }

    pub fn get_host_name() -> String {
        std::env::var("COMPUTERNAME")
            .or_else(|_| std::env::var("HOSTNAME"))
            .unwrap_or_else(|_| "Windows-PC".to_string())
    }

    pub fn snapshot(&self) -> DashboardSnapshot {
        let s = self.0.lock().unwrap();
        let host_name = Self::get_host_name();
        let local_ip = Self::get_local_ip();
        let encoded_name = url_encode(&host_name);
        let qr_uri = if s.require_pin {
            format!("dv://{}:{}?pin={}&name={}", local_ip, CONTROL_PORT, s.pin, encoded_name)
        } else {
            format!("dv://{}:{}?name={}", local_ip, CONTROL_PORT, encoded_name)
        };
        let qr_svg = render_qr_svg(&qr_uri);

        DashboardSnapshot {
            host_name,
            local_ip,
            tcp_port: CONTROL_PORT,
            pin: s.pin.clone(),
            require_pin: s.require_pin,
            qr_svg,
            qr_uri,
            ffmpeg_found: s.ffmpeg_path.is_some(),
            ffmpeg_path: s.ffmpeg_path.clone().unwrap_or_default(),
            available_encoders: s.available_encoders.clone(),
            monitors: s.monitors.clone(),
            config: s.config.clone(),
            client: s.client.clone(),
            stats: s.stats.clone(),
            logs: s.logs.iter().cloned().collect(),
        }
    }
}

pub fn generate_pin() -> String {
    let mut rng = rand::thread_rng();
    format!("{:06}", rng.gen_range(0..1_000_000u32))
}

fn render_qr_svg(data: &str) -> String {
    use qrcode::render::svg;
    use qrcode::QrCode;
    match QrCode::new(data.as_bytes()) {
        Ok(code) => code
            .render::<svg::Color>()
            .min_dimensions(180, 180)
            .dark_color(svg::Color("#0a0c16"))
            .light_color(svg::Color("#ffffff"))
            .quiet_zone(true)
            .build(),
        Err(_) => String::new(),
    }
}

fn url_encode(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for b in input.bytes() {
        if b.is_ascii_alphanumeric() || b == b'-' || b == b'_' || b == b'.' {
            out.push(b as char);
        } else if b == b' ' {
            out.push_str("%20");
        } else {
            out.push_str(&format!("%{:02X}", b));
        }
    }
    out
}
