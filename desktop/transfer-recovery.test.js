const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs"),
  os = require("node:os"),
  path = require("node:path"),
  http = require("node:http"),
  crypto = require("node:crypto");
const { createBridge } = require("./transfer-bridge");
const { createDiscovery } = require("./discovery");
test("transfers survive restart, resume chunks, isolate devices, and support range/pause/history", async () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "watchlink-recovery-"));
  let bridge = createBridge(root);
  const peer = bridge.profiles.pair({ id: "phone-a", name: "Phone A" });
  const other = bridge.profiles.pair({ id: "phone-b", name: "Phone B" });
  const server = http.createServer(async (req, res) => {
    if (!(await bridge.handle(req, res))) res.end();
  });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const base = "http://127.0.0.1:" + server.address().port;
  const headers = { Authorization: "Bearer " + peer.token };
  const request = (route, options = {}) =>
    fetch(base + route, {
      ...options,
      headers: { ...headers, ...options.headers },
    });
  const id = crypto.randomUUID(),
    data = crypto.randomBytes(1024 * 1024 + 33);
  const init = () =>
    request("/native/uploads", {
      method: "POST",
      body: JSON.stringify({ id, name: "picture.jpg", size: data.length }),
    });
  try {
    assert.deepEqual(await (await init()).json(), {
      offset: 0,
      complete: false,
    });
    const send = (offset, bytes) =>
      request("/native/uploads/" + id + "?offset=" + offset, {
        method: "PUT",
        body: bytes,
      });
    assert.equal((await send(5, data.subarray(0, 10))).status, 409);
    assert.equal((await send(0, data.subarray(0, 1024 * 1024))).status, 200);
    bridge = createBridge(root);
    assert.deepEqual(await (await init()).json(), {
      offset: 1024 * 1024,
      complete: false,
    });
    assert.equal(
      (
        await request("/native/uploads/" + id + "?offset=1048576", {
          method: "PUT",
          headers: { Authorization: "Bearer " + other.token },
          body: data.subarray(1048576),
        })
      ).status,
      404,
    );
    assert.equal((await send(1048576, data.subarray(1048576))).status, 200);
    const row = bridge.ledger.find(id);
    assert.equal(row.state, "complete");
    assert.deepEqual(fs.readFileSync(row.file), data);
    assert.deepEqual(await (await init()).json(), {
      offset: data.length,
      complete: true,
    });
    const source = path.join(root, "source.pdf");
    fs.writeFileSync(source, data);
    bridge = createBridge(root, () => {}, { activeProfile: () => peer.id });
    bridge.enqueue([source]);
    const queued = [...bridge.queue.values()][0];
    bridge.pause(queued.id, true);
    bridge = createBridge(root);
    assert.equal(bridge.queue.get(queued.id).state, "paused");
    assert.equal((await request("/native/file?id=" + queued.id)).status, 423);
    assert.equal(
      (
        await request("/native/file?id=" + queued.id, {
          headers: { Authorization: "Bearer " + other.token },
        })
      ).status,
      403,
    );
    bridge.pause(queued.id, false);
    const response = await request("/native/file?id=" + queued.id, {
      headers: { Range: "bytes=1048576-" },
    });
    assert.equal(response.status, 206);
    assert.deepEqual(
      Buffer.from(await response.arrayBuffer()),
      data.subarray(1048576),
    );
    await request("/native/ack?id=" + queued.id, { method: "POST" });
    bridge = createBridge(root);
    assert.equal(bridge.queue.size, 0);
    assert.equal(bridge.ledger.find(queued.id).state, "complete");
    bridge.profiles.rename(peer.id, "My phone");
    assert.equal(bridge.profiles.list()[0].alias, "My phone");
    bridge.profiles.forget(peer.id);
    assert.equal((await request("/native/inbox")).status, 401);
  } finally {
    await new Promise((resolve) => server.close(resolve));
    assert.equal(path.dirname(root), os.tmpdir());
    assert.match(path.basename(root), /^watchlink-recovery-/);
    fs.rmSync(root, { recursive: true, force: true });
  }
});
test("discovery identity persists and pairing guesses are rate limited", () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "watchlink-discovery-"));
  try {
    const discovery = createDiscovery(root, () => ({}));
    const code = discovery.pairingCode().code;
    assert.match(code, /^\d{6}$/);
    assert.equal(discovery.checkCode(code, "phone"), true);
    for (let i = 0; i < 7; i++)
      assert.equal(discovery.checkCode("wrong", "phone"), false);
    assert.equal(discovery.checkCode(code, "phone"), false);
    assert.equal(discovery.checkCode(code, "second-phone"), true);
    assert.equal(
      createDiscovery(root, () => ({})).identity.id,
      discovery.identity.id,
    );
  } finally {
    assert.equal(path.dirname(root), os.tmpdir());
    assert.match(path.basename(root), /^watchlink-discovery-/);
    fs.rmSync(root, { recursive: true, force: true });
  }
});
