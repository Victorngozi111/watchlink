const fs = require("node:fs"),
  path = require("node:path");
const { execFileSync } = require("node:child_process");
const root = path.resolve(__dirname, ".."),
  desktop = path.join(root, "desktop");
const win = process.platform === "win32";
const target = path.join(root, "dist", win ? "windows" : "deb/opt/watchlink");
if (fs.existsSync(target)) throw Error("Start with a clean output directory");
const runtime = path.join(desktop, "node_modules/electron/dist");
fs.cpSync(runtime, target, {
  recursive: true,
  filter: (p) => path.basename(p) !== "default_app.asar",
});
fs.renameSync(
  path.join(target, win ? "electron.exe" : "electron"),
  path.join(target, win ? "WatchLink.exe" : "watchlink"),
);
const app = path.join(target, "resources/app");
fs.mkdirSync(app, { recursive: true });
for (const name of fs.readdirSync(desktop)) {
  if (
    (name.endsWith(".js") && !name.endsWith(".test.js")) ||
    ["watchlink.ico", "index.html", "style.css", "package.json", "package-lock.json"].includes(
      name,
    )
  )
    fs.copyFileSync(path.join(desktop, name), path.join(app, name));
}
for (const name of ["LICENSE", "THIRD_PARTY.md"])
  fs.copyFileSync(path.join(root, name), path.join(app, name));
execFileSync(
  win ? "cmd.exe" : "npm",
  [
    ...(win ? ["/d", "/c", "npm.cmd"] : []),
    "ci",
    "--omit=dev",
    "--ignore-scripts",
    "--no-audit",
    "--no-fund",
  ],
  { cwd: app, stdio: "inherit" },
);
if (win) {
  fs.copyFileSync(path.join(root, "dist/LaptopInput.exe"), path.join(app, "LaptopInput.exe"));
  const tools = path.join(root, "dist/scrcpy-win64-v4.1");
  for (const name of fs.readdirSync(tools)) {
    if (!/\.(dll|exe|txt|png)$/.test(name) && name !== "scrcpy-server")
      continue;
    const dest = path.join(target, "resources/scrcpy");
    fs.mkdirSync(dest, { recursive: true });
    fs.copyFileSync(path.join(tools, name), path.join(dest, name));
  }
}
for (const name of ["tools", "network", "transfer-bridge", "exchange"])
  require(path.join(app, name + ".js"));
