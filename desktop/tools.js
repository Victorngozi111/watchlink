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
async function mirror(win, dialog, record) {
  if (session) return "Close the existing mirror window first";
  const exe =
    process.platform === "win32" &&
    fs.existsSync(path.join(process.resourcesPath, "scrcpy", "scrcpy.exe"))
      ? path.join(process.resourcesPath, "scrcpy", "scrcpy.exe")
      : "scrcpy";
  const args = [
    "--select-usb",
    "--no-audio",
    "--no-clipboard-autosync",
    "--no-control",
    "--max-fps=30",
  ];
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
    session = proc;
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
module.exports = { qr, folder, mirror };
