use crate::protocol::MonitorInfo;

#[cfg(windows)]
pub fn enable_dpi_awareness() {
    use windows_sys::Win32::UI::HiDpi::{
        SetProcessDpiAwarenessContext, DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2,
    };
    unsafe {
        let _ = SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
    }
}

#[cfg(not(windows))]
pub fn enable_dpi_awareness() {}

#[cfg(windows)]
pub fn list_monitors() -> Vec<MonitorInfo> {
    use std::mem::size_of;
    use windows_sys::Win32::Foundation::{BOOL, LPARAM, RECT};
    use windows_sys::Win32::Graphics::Gdi::{
        EnumDisplayMonitors, GetMonitorInfoW, HDC, HMONITOR, MONITORINFOEXW,
    };

    unsafe extern "system" fn enum_proc(
        hmonitor: HMONITOR,
        _hdc: HDC,
        _lprect: *mut RECT,
        lparam: LPARAM,
    ) -> BOOL {
        let list = &mut *(lparam as *mut Vec<MonitorInfo>);
        let mut info: MONITORINFOEXW = std::mem::zeroed();
        info.monitorInfo.cbSize = size_of::<MONITORINFOEXW>() as u32;
        if GetMonitorInfoW(hmonitor, &mut info.monitorInfo as *mut _) != 0 {
            let r = info.monitorInfo.rcMonitor;
            let width = (r.right - r.left).max(1) as u32;
            let height = (r.bottom - r.top).max(1) as u32;
            let is_primary = (info.monitorInfo.dwFlags & 1) != 0;
            let raw_name: Vec<u16> = info
                .szDevice
                .iter()
                .copied()
                .take_while(|&c| c != 0)
                .collect();
            let dev = String::from_utf16_lossy(&raw_name);
            let idx = list.len() as u32;
            let label = if is_primary {
                format!("Monitor {} (Principal) - {}x{}", idx + 1, width, height)
            } else {
                format!("Monitor {} ({}) - {}x{}", idx + 1, dev.trim_start_matches(r"\\.\"), width, height)
            };
            list.push(MonitorInfo {
                index: idx,
                name: label,
                left: r.left,
                top: r.top,
                width,
                height,
                is_primary,
            });
        }
        1
    }

    let mut monitors: Vec<MonitorInfo> = Vec::new();
    unsafe {
        let ptr = &mut monitors as *mut Vec<MonitorInfo> as LPARAM;
        EnumDisplayMonitors(std::ptr::null_mut(), std::ptr::null(), Some(enum_proc), ptr);
    }

    // Ensure primary monitor is sorted first so index 0 matches ddagrab output_idx=0 typically
    monitors.sort_by_key(|m| if m.is_primary { 0 } else { 1 });
    for (i, m) in monitors.iter_mut().enumerate() {
        m.index = i as u32;
    }

    if monitors.is_empty() {
        monitors.push(MonitorInfo {
            index: 0,
            name: "Monitor 1 (1920x1080)".to_string(),
            left: 0,
            top: 0,
            width: 1920,
            height: 1080,
            is_primary: true,
        });
    }
    monitors
}

#[cfg(not(windows))]
pub fn list_monitors() -> Vec<MonitorInfo> {
    vec![MonitorInfo {
        index: 0,
        name: "Monitor 1 (1920x1080)".to_string(),
        left: 0,
        top: 0,
        width: 1920,
        height: 1080,
        is_primary: true,
    }]
}
