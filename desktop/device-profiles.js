const path = require("path");
const crypto = require("crypto");
const { durableState } = require("./durable-state");
function createProfiles(root) {
  const db = durableState(
    path.join(root, ".watchlink-private", "devices.json"),
    { peers: [] },
  );
  function byToken(token) {
    return db.state.peers.find((peer) => peer.token === token);
  }
  function pair(info) {
    const id = String(info.id || crypto.randomUUID()).slice(0, 100);
    let peer = db.state.peers.find((p) => p.id === id);
    if (!peer) {
      peer = { id };
      db.state.peers.push(peer);
    }
    Object.assign(peer, {
      name: String(info.name || "Android phone").slice(0, 80),
      ip: info.ip,
      token: crypto.randomBytes(32).toString("hex"),
      lastSeen: Date.now(),
      capabilities: info.capabilities || {},
      sdk: info.sdk || 0,
    });
    db.save();
    return peer;
  }
  function hello(token, info, ip) {
    let peer = byToken(token);
    if (!peer) peer = pair({ ...info, ip });
    peer.ip = ip;
    peer.lastSeen = Date.now();
    peer.name = String(info.name || peer.name).slice(0, 80);
    peer.capabilities = info.capabilities || peer.capabilities;
    peer.sdk = Number(info.sdk) || peer.sdk;
    db.save();
    return peer;
  }
  return {
    pair,
    hello,
    byToken,
    list: () => db.state.peers.map(({ token, ...peer }) => peer),
    rename(id, name) {
      const peer = db.state.peers.find((p) => p.id === id);
      if (!peer) throw new Error("Device not found");
      peer.alias = String(name).trim().slice(0, 80);
      db.save();
    },
    forget(id) {
      db.state.peers = db.state.peers.filter((p) => p.id !== id);
      db.save();
    },
  };
}
module.exports = { createProfiles };
