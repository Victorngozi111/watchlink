// Package the actual desktop layout and controls with an in-memory example.
const fs = require("node:fs");
const path = require("node:path");
const read = (name) => fs.readFileSync(path.join(__dirname, name), "utf8");
function build() {
  const html = read("../desktop/index.html")
    .replace(
      /<meta\s+http-equiv="Content-Security-Policy"[\s\S]*?\/>/,
      `<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'none'; base-uri 'none'; form-action 'none'">`,
    )
    .replace(
      '<link rel="stylesheet" href="style.css" />',
      () => "<style>" + read("../desktop/style.css") + "</style>",
    )
    .replace('<script defer src="view.js"></script>', "")
    .replace(
      "<header>",
      `<aside style="color:#101d24;background:#83eed1;border-radius:12px;padding:13px;margin-bottom:20px;display:flex;align-items:center;justify-content:space-between;gap:12px"><div><b>WatchLink desktop preview</b><br>Sample files only. Select Retry interrupted files, then Simulate Receive.</div><button style="color:white" id="receive">Simulate Receive</button><button style="color:white" id="restart">Reset</button></aside><header>`,
    )
    .replace(
      "</body>",
      () =>
        "<script>" +
        read("sample.js") +
        "\n</script><script>" +
        read("../desktop/view.js") +
        "\n</script></body>",
    );
  if (
    html.includes('src="view.js"') ||
    html.includes('href="style.css"') ||
    !html.includes('id="receive"')
  )
    throw Error("Desktop markup changed. Update preview packaging.");
  return html;
}
if (require.main === module) {
  fs.writeFileSync(process.argv[2] || "WatchLink-preview.html", build());
}
module.exports = build;
