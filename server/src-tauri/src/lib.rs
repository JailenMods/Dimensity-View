mod audio;
mod discovery;
mod encoder;
mod input;
mod monitors;
mod protocol;
mod server;
mod state;

use crate::protocol::StreamConfig;
use crate::state::{generate_pin, AppState, DashboardSnapshot};
use tauri::{
    menu::{Menu, MenuItem},
    tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent},
    Manager, State, WindowEvent,
};

#[tauri::command]
fn get_snapshot(state: State<'_, AppState>) -> DashboardSnapshot {
    state.snapshot()
}

#[tauri::command]
fn regenerate_pin(state: State<'_, AppState>) -> DashboardSnapshot {
    {
        let mut s = state.0.lock().unwrap();
        s.pin = generate_pin();
    }
    state.log("[AUTH] PIN de emparejamiento regenerado.");
    state.snapshot()
}

#[tauri::command]
fn set_require_pin(state: State<'_, AppState>, require: bool) -> DashboardSnapshot {
    {
        let mut s = state.0.lock().unwrap();
        s.require_pin = require;
    }
    state.log(if require {
        "[AUTH] PIN obligatorio activado."
    } else {
        "[WARN] PIN desactivado (cualquier dispositivo en tu LAN podrá conectarse)."
    });
    state.snapshot()
}

#[tauri::command]
fn update_config(state: State<'_, AppState>, config: StreamConfig) -> DashboardSnapshot {
    {
        let mut s = state.0.lock().unwrap();
        s.config = config;
        s.config_generation += 1;
    }
    state.log("[CONFIG] Configuración de transmisión actualizada.");
    state.snapshot()
}

#[tauri::command]
fn disconnect_client(state: State<'_, AppState>) -> DashboardSnapshot {
    {
        let mut s = state.0.lock().unwrap();
        s.disconnect_generation += 1;
        s.client = None;
        s.video_target = None;
        s.audio_target = None;
        s.video_enabled = false;
        s.audio_enabled = false;
    }
    state.log("[AUTH] Cliente desconectado manualmente.");
    state.snapshot()
}

#[tauri::command]
fn refresh_hardware(state: State<'_, AppState>) -> DashboardSnapshot {
    let mons = monitors::list_monitors();
    let (ff, encs) = encoder::detect_ffmpeg();
    {
        let mut s = state.0.lock().unwrap();
        s.monitors = mons;
        s.ffmpeg_path = ff;
        s.available_encoders = encs;
    }
    state.log("[INFO] Hardware, monitores y FFmpeg re-escaneados.");
    state.snapshot()
}

pub fn run() {
    monitors::enable_dpi_awareness();
    let (ffmpeg_path, encoders) = encoder::detect_ffmpeg();
    let app_state = AppState::new(ffmpeg_path, encoders);

    // Start background video & audio OS workers
    encoder::spawn_video_worker(app_state.clone());
    audio::spawn_audio_worker(app_state.clone());

    let net_state = app_state.clone();
    tauri::Builder::default()
        .manage(app_state)
        .setup(move |app| {
            // Spawn async discovery + TCP control server on Tauri's Tokio runtime
            let s1 = net_state.clone();
            let s2 = net_state.clone();
            tauri::async_runtime::spawn(async move {
                discovery::run_discovery(s1).await;
            });
            tauri::async_runtime::spawn(async move {
                server::run_control_server(s2).await;
            });

            // System tray setup
            let show_i = MenuItem::with_id(app, "show", "Abrir Dimensity View", true, None::<&str>)?;
            let quit_i = MenuItem::with_id(app, "quit", "Salir", true, None::<&str>)?;
            let menu = Menu::with_items(app, &[&show_i, &quit_i])?;

            let mut tray_builder = TrayIconBuilder::new()
                .menu(&menu)
                .tooltip("Dimensity View — Servidor LAN")
                .show_menu_on_left_click(false)
                .on_menu_event(|app, event| match event.id.as_ref() {
                    "show" => {
                        if let Some(w) = app.get_webview_window("main") {
                            let _ = w.show();
                            let _ = w.unminimize();
                            let _ = w.set_focus();
                        }
                    }
                    "quit" => {
                        app.exit(0);
                    }
                    _ => {}
                })
                .on_tray_icon_event(|tray, event| {
                    if let TrayIconEvent::Click {
                        button: MouseButton::Left,
                        button_state: MouseButtonState::Up,
                        ..
                    } = event
                    {
                        if let Some(w) = tray.app_handle().get_webview_window("main") {
                            let _ = w.show();
                            let _ = w.unminimize();
                            let _ = w.set_focus();
                        }
                    }
                });

            if let Some(icon) = app.default_window_icon().cloned() {
                tray_builder = tray_builder.icon(icon);
            }
            tray_builder.build(app)?;

            // Close button hides to system tray so streaming keeps running
            if let Some(win) = app.get_webview_window("main") {
                let win_clone = win.clone();
                win.on_window_event(move |event| {
                    if let WindowEvent::CloseRequested { api, .. } = event {
                        api.prevent_close();
                        let _ = win_clone.hide();
                    }
                });
            }

            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            get_snapshot,
            regenerate_pin,
            set_require_pin,
            update_config,
            disconnect_client,
            refresh_hardware
        ])
        .run(tauri::generate_context!())
        .expect("Error ejecutando Dimensity View");
}
