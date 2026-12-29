const { BrowserWindow, desktopCapturer, dialog, ipcMain, screen } = require("electron");
const { spawn } = require("node:child_process");
const { randomUUID } = require("node:crypto");
const { existsSync } = require("node:fs");
const path = require("node:path");

function laptopSession(owner, selected) {
  let session, asking = false;
  const channel = "watchlink:end-laptop-session";

  function stop() {
    const current = session;
    session = undefined;
    if (!current) return;
    clearTimeout(current.expiry);
    current.input.stdin.destroy();
    current.input.kill();
    if (!current.notice.isDestroyed()) current.notice.destroy();
  }

  ipcMain.on(channel, (event) => {
    if (event.sender === session?.notice.webContents) stop();
  });
  owner.once("closed", () => {
    stop();
    ipcMain.removeAllListeners(channel);
  });
  screen.on("display-metrics-changed", stop);
  screen.on("display-removed", stop);
  owner.once("closed", () => {
    screen.off("display-metrics-changed", stop);
    screen.off("display-removed", stop);
  });

  function renew(current) {
    clearTimeout(current.expiry);
    current.expiry = setTimeout(stop, 8000);
  }

  async function start(peer, pending) {
    if (process.platform !== "win32") return { error: "Laptop sharing is currently available on Windows." };
    const helper = [path.join(__dirname, "LaptopInput.exe"), path.join(__dirname, "../dist/LaptopInput.exe")].find(existsSync);
    if (!helper) return { error: "Install a WatchLink Windows build that includes laptop sharing." };
    if (session || asking) return { error: "A laptop sharing session or request is already open." };
    asking = true;
    try {
      if (owner.isMinimized()) owner.restore();
      owner.show();
      const answer = await dialog.showMessageBox(owner, {
        title: "Share your laptop with WatchLink?",
        message: peer.name + " wants to view and control your main display.",
        detail: "The phone can see everything on this display and use your mouse and keyboard. You can stop sharing at any time.",
        buttons: ["Decline", "Share and allow control"],
        defaultId: 0, cancelId: 0,
      });
      if (answer.response !== 1 || !pending()) return { error: "Laptop sharing was declined or cancelled." };

      const display = screen.getPrimaryDisplay();
      const notice = new BrowserWindow({
        width: 360, height: 125, resizable: false, minimizable: false,
        title: "WatchLink • Laptop sharing", alwaysOnTop: true, autoHideMenuBar: true,
        webPreferences: { sandbox: true, contextIsolation: true, preload: path.join(__dirname, "laptop-stop.js") },
      });
      notice.webContents.setWindowOpenHandler(() => ({ action: "deny" }));
      notice.webContents.on("will-navigate", (event) => event.preventDefault());
      const input = spawn(helper, [], { windowsHide: true, stdio: ["pipe", "ignore", "ignore"] });
      const current = { id: randomUUID(), peer: peer.id, display, notice, input, lastFrame: 0 };
      session = current;
      notice.once("closed", () => { if (session === current) stop(); });
      input.once("error", () => { if (session === current) stop(); });
      input.once("exit", () => { if (session === current) stop(); });
      input.stdin.on("error", () => { if (session === current) stop(); });
      renew(current);
      try {
        await notice.loadURL("data:text/html," + encodeURIComponent(
          '<meta charset="utf-8"><body style="font:16px system-ui;text-align:center;background:#091420;color:white"><p>WatchLink is sharing this display</p><button id="stop">Stop sharing</button>'
        ));
      } catch {
        if (session === current) stop();
      }
      return session === current ? { id: current.id } : { error: "Could not start laptop sharing." };
    } finally { asking = false; }
  }

  async function request(peer, data, pending) {
    if (data.action === "start") return start(peer, pending);
    const current = session;
    if (!current || current.peer !== peer.id || current.id !== data.id)
      return { error: "Laptop sharing ended." };
    if (data.action === "stop") { stop(); return {}; }
    if (data.action !== "frame" || !pending()) return { error: "Laptop sharing ended." };
    if (current.busy || Date.now() - current.lastFrame < 80) return {};
    current.busy = true;
    current.lastFrame = Date.now();
    renew(current);
    try {
      const input = data.input;
      if (input && !current.input.stdin.writableNeedDrain) {
        const { bounds } = current.display;
        if (["click", "right", "double", "drag", "scroll"].includes(input.kind) &&
            [input.x, input.y].every(value => Number.isFinite(value) && value >= 0 && value <= 1)) {
          const point = (x, y) => screen.dipToScreenPoint({
            x: bounds.x + Math.round(x * (bounds.width - 1)),
            y: bounds.y + Math.round(y * (bounds.height - 1)),
          });
          let destination;
          if (input.kind === "drag" &&
              [input.endX, input.endY].every(value => Number.isFinite(value) && value >= 0 && value <= 1))
            destination = point(input.endX, input.endY);
          if (input.kind !== "drag" || destination) {
            current.input.stdin.write(JSON.stringify({
              kind: input.kind, ...point(input.x, input.y), destination, down: input.down === true,
            }) + "\n");
          }
        } else if (input.kind === "text" && typeof input.text === "string" && input.text.length <= 400) {
          current.input.stdin.write(JSON.stringify({ kind: "text", text: input.text }) + "\n");
        } else if (input.kind === "key" && ["Enter", "Escape", "Backspace", "Tab", "Up", "Down", "Left", "Right"].includes(input.key)) {
          current.input.stdin.write(JSON.stringify({ kind: "key", key: input.key }) + "\n");
        }
      }
      const { width, height } = current.display.size;
      const scale = Math.min(1, 1280 / width, 900 / height);
      const sources = await desktopCapturer.getSources({
        types: ["screen"],
        thumbnailSize: { width: Math.round(width * scale), height: Math.round(height * scale) },
      });
      if (current !== session || !pending() || selected()?.id !== peer.id) return { error: "Laptop sharing ended." };
      const image = sources.find(source => source.display_id === String(current.display.id))?.thumbnail;
      if (!image || image.isEmpty()) { stop(); return { error: "Could not capture the main display." }; }
      return { image: image.toJPEG(72).toString("base64") };
    } finally { current.busy = false; }
  }

  return { request, stop };
}
module.exports = { laptopSession };
