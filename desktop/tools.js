const fs = require("node:fs");
const path = require("node:path");
const { spawn } = require("node:child_process");
const { randomUUID } = require("node:crypto");
const qrcode = require("qrcode-generator");
const { zipFolder } = require("./exchange");

let previous, matrix;
function qr(pin, code) {
  const text = "WL1:" + pin + ":" + code;
  if (previous !== text) {
    const qr = qrcode(0, "M");
    qr.addData(text);
    qr.make();
    matrix = Array.from({ length: qr.getModuleCount() }, (_, r) =>
      Array.from({ length: qr.getModuleCount() }, (_, c) =>
        qr.isDark(r, c) ? 1 : 0,
      ).join(""),
    );
    previous = text;
  }
  return matrix;
}
async function folder(win, dialog, link, peer) {
  const result = await dialog.showOpenDialog(win, {
    title: "Choose a folder to zip",
    properties: ["openDirectory"],
  });
  if (result.canceled) return "";
  const dir = result.filePaths[0],
    name = path.basename(dir);
  if (!name) throw Error("Pick a folder inside this drive");
  const answer = await dialog.showMessageBox(win, {
    type: "question",
    buttons: ["Cancel", "Send ZIP"],
    defaultId: 0,
    cancelId: 0,
    message: "Send " + name + " to " + peer.name + "?",
    detail: "Includes subfolders. Dotfiles and links are excluded.",
  });
  if (answer.response !== 1) return "";
  const dest = path.join(
    link.bridge.received,
    "..",
    ".watchlink-private",
    randomUUID() + ".zip",
  );
  try {
    await zipFolder(dir, dest);
    link.select(peer.id);
    const bridge = link.bridge;
    bridge.enqueue([dest]);
    const item = [...bridge.queue.values()].find((i) => i.file === dest);
    item.temporary = true;
    item.name = name + ".zip";
    bridge.ledger.record({ ...item, direction: "sent" });
    return "Queued " + item.name;
  } catch (e) {
    fs.rmSync(dest, { force: true });
    throw e;
  }
}
let session;
function playback(options = {}, record = false) {
  const wired = options.connection !== "wifi";
  const args = [
    wired ? "--select-usb" : "--select-tcpip",
    "--no-clipboard-autosync",
  ];
  if (record || !options.sound) args.push("--no-audio");
  if (record || !(options.control || options.separate || options.dark))
    args.push("--no-control");
  if (options.movie) {
    const delay = Math.max(
      -150,
      Math.min(150, parseInt(options.delay, 10) || 0),
    );
    const buffer = wired ? 55 : 100;
    args.push(
      "--max-fps=30",
      "--video-codec=h264",
      "--video-bit-rate=" + (wired ? "6M" : "3M"),
      "--video-buffer=" + (buffer + Math.max(0, -delay)),
    );
    if (!record && options.sound)
      args.push("--audio-buffer=" + (buffer + Math.max(0, delay)));
    if (!wired) args.push("--max-size=1280");
  } else args.push("--max-fps=60");
  if (
    (wired || !options.movie) &&
    ["720", "1080", "1440", "1920"].includes(options.size)
  )
    args.push("--max-size=" + options.size);
  if (options.full) args.push("--fullscreen");
  if (options.top) args.push("--always-on-top");
  if (!record && options.separate) args.push("--new-display");
  else if (!record && options.dark) args.push("--turn-screen-off");
  return args;
}
async function mirror(win, dialog, record, options = {}) {
  if (session) return "Close the existing mirror window first";
  const exe =
    process.platform === "win32" &&
    fs.existsSync(path.join(process.resourcesPath, "scrcpy", "scrcpy.exe"))
      ? path.join(process.resourcesPath, "scrcpy", "scrcpy.exe")
      : "scrcpy";
  if (!options.connection || options.connection === "auto") {
    const adb =
      exe === "scrcpy" ? "adb" : path.join(path.dirname(exe), "adb.exe");
    const output = await require("node:util").promisify(
      require("node:child_process").execFile,
    )(adb, ["devices"], { windowsHide: true, timeout: 8000 });
    const devices = output.stdout
      .split(/\r?\n/)
      .filter((line) => /\sdevice$/.test(line));
    if (!devices.length) throw Error("Approve USB or wireless debugging first");
    options = {
      ...options,
      connection: devices.some(
        (line) => !line.includes(":") && !line.includes("_adb-tls-connect"),
      )
        ? "usb"
        : "wifi",
    };
  }
  const args = playback(options, record);
  let file;
  if (record) {
    const pick = await dialog.showSaveDialog(win, {
      title: "Record phone screen without audio",
      defaultPath: "WatchLink-" + Date.now() + ".mp4",
      filters: [{ name: "MP4 video", extensions: ["mp4"] }],
    });
    if (pick.canceled) return "";
    file = pick.filePath;
    if (!file.toLowerCase().endsWith(".mp4")) file += ".mp4";
    if (fs.existsSync(file)) throw Error("Choose a new file name");
    const ok = await dialog.showMessageBox(win, {
      buttons: ["Cancel", "Start recording"],
      defaultId: 0,
      cancelId: 0,
      message: "Record your phone screen?",
      detail:
        "Notifications may appear. Close the recording window to stop and save the video.",
    });
    if (ok.response !== 1) return "";
    args.push("--record=" + file);
  }
  args.push(
    "--window-title=" +
      (record ? "RECORDING    Close this window to save" : "WatchLink mirror"),
  );
  if (session) return "Close the existing mirror window first";
  return new Promise((resolve) => {
    const proc = spawn(exe, args, { windowsHide: true, stdio: "ignore" });
    session = proc; proc.recording = record;
    proc.once("error", () => {
      if (session === proc) session = null;
      resolve("Install scrcpy and reconnect your phone by USB");
    });
    proc.once("close", (code) => {
      if (session === proc) session = null;
      resolve(
        code
          ? "Check your USB cable and approve debugging on the phone"
          : record
            ? fs.existsSync(file)
              ? "Saved " + file
              : "Recording was not saved"
            : "Mirror closed",
      );
    });
  });
}
module.exports = { screen:()=>session?(session.recording?"record":"mirror"):"idle", qr, folder, mirror, playback };
