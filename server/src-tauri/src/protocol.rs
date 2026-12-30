use serde::{Deserialize, Serialize};

pub const DISCOVERY_PORT: u16 = 48620;
pub const CONTROL_PORT: u16 = 48621;
pub const VIDEO_MTU_PAYLOAD: usize = 1380;
pub const VIDEO_MAGIC: [u8; 2] = *b"DV";
pub const AUDIO_MAGIC: [u8; 2] = *b"DA";
pub const DISCOVER_PROBE: &[u8] = b"DV_DISCOVER";
pub const APP_VERSION: &str = "1.0.0";

pub const FLAG_CONFIG: u8 = 1 << 0;
pub const FLAG_KEYFRAME: u8 = 1 << 1;
pub const FLAG_HEVC: u8 = 1 << 2;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MonitorInfo {
    pub index: u32,
    pub name: String,
    pub left: i32,
    pub top: i32,
    pub width: u32,
    pub height: u32,
    pub is_primary: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StreamConfig {
    pub monitor_index: u32,
    /// 0 = native monitor width
    pub width: u32,
    /// 0 = native monitor height
    pub height: u32,
    pub fps: u32,
    pub bitrate_mbps: u32,
    /// "h264" or "hevc"
    pub codec: String,
    /// "auto", "nvenc", "amf", "qsv", "x264"
    pub encoder: String,
    pub draw_cursor: bool,
}

impl Default for StreamConfig {
    fn default() -> Self {
        Self {
            monitor_index: 0,
            width: 0,
            height: 0,
            fps: 60,
            bitrate_mbps: 18,
            codec: "hevc".to_string(),
            encoder: "auto".to_string(),
            draw_cursor: true,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HostBeacon {
    pub magic: String,
    pub version: String,
    pub name: String,
    pub ip: String,
    pub tcp_port: u16,
    pub monitors: Vec<MonitorInfo>,
    pub encoders: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct KeyStroke {
    pub scancode: u16,
    pub extended: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "type")]
pub enum ClientMessage {
    Auth {
        pin: String,
        device_name: String,
        udp_video_port: u16,
        udp_audio_port: u16,
    },
    MouseMoveRel {
        dx: i32,
        dy: i32,
    },
    MouseMoveAbs {
        x: f32,
        y: f32,
    },
    MouseButton {
        button: u8,
        down: bool,
    },
    MouseWheel {
        dx: i32,
        dy: i32,
    },
    Key {
        scancode: u16,
        extended: bool,
        down: bool,
    },
    Text {
        text: String,
    },
    MediaKey {
        vk: u16,
    },
    Combo {
        keys: Vec<KeyStroke>,
    },
    StreamControl {
        video_enabled: bool,
        audio_enabled: bool,
    },
    UpdateConfig {
        config: StreamConfig,
    },
    ClipboardSet {
        text: String,
    },
    ClipboardGet,
    RequestKeyframe,
    Ping {
        ts_ms: u64,
    },
    PowerAction {
        action: String,
    },
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "type")]
pub enum ServerMessage {
    AuthResult {
        ok: bool,
        reason: String,
        host_name: String,
        monitors: Vec<MonitorInfo>,
        encoders: Vec<String>,
        active_config: StreamConfig,
    },
    Pong {
        ts_ms: u64,
    },
    Stats {
        encode_fps: f32,
        bitrate_kbps: u32,
        encoder_name: String,
        codec: String,
        width: u32,
        height: u32,
    },
    ClipboardData {
        text: String,
    },
    ConfigApplied {
        config: StreamConfig,
        width: u32,
        height: u32,
        encoder_name: String,
    },
    Error {
        message: String,
    },
}

pub fn build_video_header(
    flags: u8,
    frame_id: u32,
    chunk_idx: u16,
    chunk_count: u16,
    payload_len: u16,
    ts_low_ms: u16,
) -> [u8; 16] {
    let mut h = [0u8; 16];
    h[0] = VIDEO_MAGIC[0];
    h[1] = VIDEO_MAGIC[1];
    h[2] = flags;
    h[3] = 0;
    h[4..8].copy_from_slice(&frame_id.to_be_bytes());
    h[8..10].copy_from_slice(&chunk_idx.to_be_bytes());
    h[10..12].copy_from_slice(&chunk_count.to_be_bytes());
    h[12..14].copy_from_slice(&payload_len.to_be_bytes());
    h[14..16].copy_from_slice(&ts_low_ms.to_be_bytes());
    h
}

pub fn build_audio_header(seq: u16, sample_rate_khz: u8, channels: u8, payload_len: u16) -> [u8; 8] {
    let mut h = [0u8; 8];
    h[0] = AUDIO_MAGIC[0];
    h[1] = AUDIO_MAGIC[1];
    h[2..4].copy_from_slice(&seq.to_be_bytes());
    h[4] = sample_rate_khz;
    h[5] = channels;
    h[6..8].copy_from_slice(&payload_len.to_be_bytes());
    h
}
