use crate::protocol::{HostBeacon, APP_VERSION, CONTROL_PORT, DISCOVERY_PORT, DISCOVER_PROBE};
use crate::state::AppState;
use tokio::net::UdpSocket;

pub async fn run_discovery(state: AppState) {
    let socket = match UdpSocket::bind(format!("0.0.0.0:{}", DISCOVERY_PORT)).await {
        Ok(s) => s,
        Err(e) => {
            state.log(format!("[ERROR] No se pudo abrir UDP {}: {}", DISCOVERY_PORT, e));
            return;
        }
    };
    let _ = socket.set_broadcast(true);
    state.log(format!("[NET] Discovery LAN escuchando en UDP {}", DISCOVERY_PORT));

    let mut buf = [0u8; 256];
    loop {
        match socket.recv_from(&mut buf).await {
            Ok((len, src)) => {
                if &buf[..len] == DISCOVER_PROBE {
                    let (monitors, encoders) = {
                        let s = state.0.lock().unwrap();
                        (s.monitors.clone(), s.available_encoders.clone())
                    };
                    let beacon = HostBeacon {
                        magic: "DV_HOST".to_string(),
                        version: APP_VERSION.to_string(),
                        name: AppState::get_host_name(),
                        ip: AppState::get_local_ip(),
                        tcp_port: CONTROL_PORT,
                        monitors,
                        encoders,
                    };
                    if let Ok(payload) = serde_json::to_vec(&beacon) {
                        let _ = socket.send_to(&payload, src).await;
                    }
                }
            }
            Err(_) => {
                tokio::time::sleep(std::time::Duration::from_millis(100)).await;
            }
        }
    }
}
