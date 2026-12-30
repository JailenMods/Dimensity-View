const invoke = window.__TAURI__.core.invoke;

let formInitialized = false;
let lastQrUri = "";

const el = (id) => document.getElementById(id);

function render(snap) {
  el("hostInfo").textContent = `${snap.host_name} • Se minimiza a la bandeja al cerrar`;
  el("ipText").textContent = snap.local_ip;
  el("portText").textContent = snap.tcp_port;
  el("pinText").textContent = snap.require_pin ? snap.pin : "LIBRE";
  el("chkPin").checked = snap.require_pin;

  if (snap.qr_uri !== lastQrUri && snap.qr_svg) {
    lastQrUri = snap.qr_uri;
    el("qrBox").innerHTML = snap.qr_svg;
  }

  const ff = el("ffmpegBadge");
  if (snap.ffmpeg_found) {
    ff.textContent = `FFmpeg OK (${snap.available_encoders.join("/").toUpperCase()})`;
    ff.className = "badge badge-ok";
  } else {
    ff.textContent = "Falta FFmpeg";
    ff.className = "badge badge-warn";
  }

  const cb = el("connBadge");
  const cbox = el("clientBox");
  if (snap.client) {
    cb.textContent = `Conectado: ${snap.client.device_name}`;
    cb.className = "badge badge-ok";
    cbox.style.display = "flex";
    el("clientName").textContent = snap.client.device_name;
    const mode = snap.client.video_enabled ? "Video" : "Solo control";
    const aud = snap.client.audio_enabled ? " + Audio" : "";
    el("clientSub").textContent = `${snap.client.ip} • ${mode}${aud}`;
  } else {
    cb.textContent = "Esperando conexión";
    cb.className = "badge badge-idle";
    cbox.style.display = "none";
  }

  el("statFps").textContent = snap.stats.encode_fps.toFixed(1);
  el("statBitrate").textContent = `${(snap.stats.bitrate_kbps / 1000).toFixed(1)} Mbps`;
  el("statEncoder").textContent = snap.stats.active_encoder;
  el("statRes").textContent = snap.stats.active_resolution;

  // Populate monitor select if changed
  const selMon = el("selMonitor");
  if (selMon.options.length !== snap.monitors.length) {
    selMon.innerHTML = "";
    snap.monitors.forEach((m) => {
      const opt = document.createElement("option");
      opt.value = m.index;
      opt.textContent = m.name;
      selMon.appendChild(opt);
    });
  }

  if (!formInitialized) {
    formInitialized = true;
    selMon.value = String(snap.config.monitor_index);
    el("selRes").value = `${snap.config.width}x${snap.config.height}`;
    el("selFps").value = String(snap.config.fps);
    el("rngBitrate").value = String(snap.config.bitrate_mbps);
    el("lblBitrate").textContent = snap.config.bitrate_mbps;
    el("selCodec").value = snap.config.codec;
    el("selEncoder").value = snap.config.encoder;
    el("chkCursor").checked = snap.config.draw_cursor;
  }

  const logBox = el("logBox");
  const text = snap.logs.join("\n");
  if (logBox.textContent !== text) {
    logBox.textContent = text;
    logBox.scrollTop = logBox.scrollHeight;
  }
}

async function poll() {
  try {
    const snap = await invoke("get_snapshot");
    render(snap);
  } catch (e) {
    console.error(e);
  }
}

el("rngBitrate").addEventListener("input", (e) => {
  el("lblBitrate").textContent = e.target.value;
});

el("btnRegenPin").addEventListener("click", async () => {
  render(await invoke("regenerate_pin"));
});

el("chkPin").addEventListener("change", async (e) => {
  render(await invoke("set_require_pin", { require: e.target.checked }));
});

el("btnDisconnect").addEventListener("click", async () => {
  render(await invoke("disconnect_client"));
});

el("btnRefresh").addEventListener("click", async () => {
  formInitialized = false;
  render(await invoke("refresh_hardware"));
});

el("btnSaveCfg").addEventListener("click", async () => {
  const [w, h] = el("selRes").value.split("x").map(Number);
  const config = {
    monitor_index: Number(el("selMonitor").value) || 0,
    width: w || 0,
    height: h || 0,
    fps: Number(el("selFps").value) || 60,
    bitrate_mbps: Number(el("rngBitrate").value) || 18,
    codec: el("selCodec").value,
    encoder: el("selEncoder").value,
    draw_cursor: el("chkCursor").checked,
  };
  render(await invoke("update_config", { config }));
});

poll();
setInterval(poll, 1000);
