const dgram = require("dgram");
const crypto = require("crypto");
const os = require("os");
const path = require("path");
const { durableState } = require("./durable-state");
const MAGIC = "WATCHLINK_DISCOVER_V1";
function createDiscovery(root, description, onError = () => {}) {
  const db = durableState(
    path.join(root, ".watchlink-private", "identity.json"),
    { id: crypto.randomUUID(), name: os.hostname() },
  );
  db.save();
  let code,
    expires = 0,
    socket;
  const attempts = new Map();
  function pairingCode() {
    if (Date.now() >= expires) {
      code = String(crypto.randomInt(100000, 1000000));
      expires = Date.now() + 600000;
    }
    return { code, expires };
  }
  function checkCode(value, ip) {
    const recent = (attempts.get(ip) || []).filter(
      (t) => Date.now() - t < 60000,
    );
    if (recent.length >= 8) return false;
    recent.push(Date.now());
    attempts.set(ip, recent);
    if (attempts.size > 512) attempts.delete(attempts.keys().next().value);
    const expected = Buffer.from(pairingCode().code),
      actual = Buffer.from(String(value || ""));
    return (
      expected.length === actual.length &&
      crypto.timingSafeEqual(expected, actual)
    );
  }
  function start() {
    socket = dgram.createSocket({ type: "udp4", reuseAddr: true });
    socket.on("error", (error) => onError(error.message));
    socket.on("message", (message, remote) => {
      if (message.length > 100 || message.toString() !== MAGIC) return;
      const info = { protocol: MAGIC, ...db.state, ...description() };
      if (info.pin)
        socket.send(
          Buffer.from(JSON.stringify(info)),
          remote.port,
          remote.address,
          () => {},
        );
    });
    socket.bind(21377, "0.0.0.0");
  }
  return {
    start,
    pairingCode,
    checkCode,
    identity: db.state,
    close() {
      if (socket)
        try {
          socket.close();
        } catch {}
    },
  };
}
module.exports = { createDiscovery, MAGIC };
