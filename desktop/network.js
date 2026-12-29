const fs = require("node:fs");
const path = require("node:path");
const https = require("node:https");
const { X509Certificate } = require("node:crypto");
const { createBridge } = require("./transfer-bridge");
const { createDiscovery } = require("./discovery");

async function startLink(
  root,
  approve,
  { port = 8443, host = "0.0.0.0", discover = true } = {},
) {
  const privateDir = path.join(root, ".watchlink-private");
  fs.mkdirSync(privateDir, { recursive: true });
  const file = path.join(privateDir, "local-tls.json");
  let keys;
  if (fs.existsSync(file)) keys = JSON.parse(fs.readFileSync(file, "utf8"));
  else {
    const { cert, private: key } = await require("selfsigned").generate(
      [{ name: "commonName", value: "watchlink.local" }],
      { keySize: 2048, algorithm: "sha256" },
    );
    keys = { cert, key };
    fs.writeFileSync(file, JSON.stringify(keys), { mode: 0o600 });
  }
  const pin = new X509Certificate(keys.cert).fingerprint256
    .replaceAll(":", "")
    .toLowerCase();
  let active,
    asking = false;
  const discovery = createDiscovery(root, () => ({
    port: server.address().port,
    pin,
  }));
  const bridge = createBridge(root, () => {}, {
    activeProfile: () => active,
    identity: () => discovery.identity,
    pair: async (info, ip) => {
      if (asking || !discovery.checkCode(info.code, ip))
        throw Error("Check the pairing code");
      if (!/^[a-f0-9-]{36}$/i.test(info.id))
        throw Error("Invalid phone identifier");
      asking = true;
      try {
        const name = String(info.name || "Android phone")
          .replace(/[^a-zA-Z0-9 ._-]/g, "")
          .slice(0, 48);
        if (!(await approve(name, ip))) throw Error("Pairing cancelled");
        const peer = bridge.profiles.pair({ id: info.id, name, ip });
        active = peer.id;
        return { ...discovery.identity, token: peer.token, profileId: peer.id };
      } finally {
        asking = false;
      }
    },
  });
  const server = https.createServer(keys, async (req, res) => {
    try {
      if (req.headers.origin || !(await bridge.handle(req, res)))
        res.writeHead(404).end();
    } catch {
      if (!res.headersSent) res.writeHead(400);
      res.end();
    }
  });
  await new Promise((ok, fail) => {
    server.once("error", (error) => {
      if (error.code !== "EADDRINUSE" || port !== 8443) return fail(error);
      server.once("error", fail);
      server.listen(0, host);
    });
    server.listen(port, host, ok);
  });
  if (discover) discovery.start();
  return {
    bridge,
    discovery,
    server,
    pin,
    displayId: pin.slice(0, 10),
    selected: () =>
      bridge.profiles.list().find((p) => p.id === active) ||
      bridge.profiles.list()[0],
    select(id) {
      if (!bridge.profiles.list().some((p) => p.id === id))
        throw Error("Choose a paired phone");
      active = id;
    },
    close() {
      discovery.close();
      server.close();
      server.closeAllConnections();
    },
  };
}
module.exports = { startLink };
