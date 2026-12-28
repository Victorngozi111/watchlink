const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs"),
  os = require("node:os"),
  path = require("node:path"),
  http = require("node:http"),
  crypto = require("node:crypto");
const { createBridge } = require("./transfer-bridge");

test("automatic delivery wakes, isolates phones, resumes the same item, and deduplicates persisted pending files", async () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "watchlink-events-"));
  let bridge = createBridge(root, () => {}, { activeProfile: () => "a" });
  const a = bridge.profiles.pair({ id: "a" }),
    b = bridge.profiles.pair({ id: "b" });
  const server = http.createServer(async (req, res) => {
    await bridge.handle(req, res);
  });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const request = (route, options = {}, token = a.token) =>
    fetch("http://127.0.0.1:" + server.address().port + route, {
      ...options,
      headers: { Authorization: "Bearer " + token },
    });
  try {
    const initial = await (await request("/native/events")).json();
    assert.equal(initial.count, 0);
    assert.equal(bridge.status().online, true);
    let woke = false;
    const pending = request("/native/events?after=" + initial.revision)
      .then((r) => r.json())
      .then((r) => {
        woke = true;
        return r;
      });
    await new Promise((resolve) => setTimeout(resolve, 60));
    assert.equal(woke, false);
    const file = path.join(root, "data.bin");
    fs.writeFileSync(file, crypto.randomBytes(128));
    bridge.enqueue([file]);
    assert.equal((await pending).count, 1);
    const item = [...bridge.queue.values()][0];
    bridge.enqueue([file]);
    bridge.retry(item.id);
    assert.equal(bridge.queue.size, 1);
    assert.equal(
      (await (await request("/native/events", {}, b.token)).json()).count,
      0,
    );
    await request("/native/hold?id=" + item.id, {
      method: "POST",
      body: JSON.stringify({ error: "Not enough phone storage" }),
    });
    assert.equal(bridge.queue.get(item.id).state, "blocked");
    const held = await (await request("/native/events")).json();
    assert.equal(held.count, 0);
    bridge.retry(item.id);
    assert.equal(bridge.queue.size, 1);
    assert.equal(bridge.queue.get(item.id).state, "queued");
    // Simulate an older release's repeated retry entries and reload its database.
    const duplicate = { ...item, id: crypto.randomUUID() };
    bridge.queue.set(duplicate.id, duplicate);
    bridge.ledger.record(duplicate);
    bridge = createBridge(root, () => {}, { activeProfile: () => "a" });
    assert.equal(bridge.queue.size, 1);
    assert.equal(bridge.ledger.find(duplicate.id).state, "superseded");
    fs.appendFileSync(file, "changed");
    bridge.retry(item.id);
    assert.equal(bridge.queue.size, 1);
    assert.equal(bridge.ledger.find(item.id).state, "superseded");
    // An abandoned held connection must not keep the server alive.
    const fresh = await (await request("/native/events", {}, b.token)).json();
    const abort = new AbortController();
    const waiting = request(
      "/native/events?after=" + fresh.revision,
      { signal: abort.signal },
      b.token,
    );
    setTimeout(() => abort.abort(), 30);
    await assert.rejects(waiting, { name: "AbortError" });
  } finally {
    server.closeAllConnections();
    await new Promise((resolve) => server.close(resolve));
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test("a paired phone resumes its upload after token rotation, while another phone cannot claim it", async () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "watchlink-owner-"));
  const bridge = createBridge(root);
  let a = bridge.profiles.pair({ id: "a" });
  const b = bridge.profiles.pair({ id: "b" });
  const server = http.createServer(async (req, res) => {
    await bridge.handle(req, res);
  });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const request = (route, body, token = a.token, method = "POST") =>
    fetch("http://127.0.0.1:" + server.address().port + route, {
      method,
      body,
      headers: { Authorization: "Bearer " + token },
    });
  try {
    const id = crypto.randomUUID(),
      info = JSON.stringify({ id, name: "resume.bin", size: 8 });
    await request("/native/uploads", info);
    await request(
      "/native/uploads/" + id + "?offset=0",
      Buffer.from("1234"),
      a.token,
      "PUT",
    );
    a = bridge.profiles.pair({ id: "a" });
    assert.equal((await request("/native/uploads", info, b.token)).status, 409);
    assert.equal(
      (await (await request("/native/uploads", info)).json()).offset,
      4,
    );
    const result = await request(
      "/native/uploads/" + id + "?offset=4",
      Buffer.from("5678"),
      a.token,
      "PUT",
    );
    assert.equal((await result.json()).complete, true);
    assert.equal(
      fs.readFileSync(bridge.ledger.find(id).file, "utf8"),
      "12345678",
    );
  } finally {
    server.closeAllConnections();
    await new Promise((resolve) => server.close(resolve));
    fs.rmSync(root, { recursive: true, force: true });
  }
});
