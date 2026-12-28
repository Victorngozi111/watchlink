const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const os = require("node:os");
const http = require("node:http");
const { randomUUID } = require("node:crypto");
const { createBridge } = require("./transfer-bridge");

function fixture(t) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "watchlink-batch-"));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  return root;
}
test("recover a batch after restart, retaining the phone, file version and pauses", (t) => {
  const root = fixture(t);
  let phone = "primary";
  const open = () =>
    createBridge(root, undefined, { activeProfile: () => phone });
  let bridge = open();
  const a = bridge.profiles.pair({ id: phone, name: "A" });
  const b = bridge.profiles.pair({ id: "other", name: "B" });
  phone = a.id;
  const files = Array.from({ length: 12 }, (_, i) =>
    path.join(root, "photo" + i + ".jpg"),
  );
  files.forEach((file) => fs.writeFileSync(file, "sample"));
  bridge.enqueue(files);
  const rows = bridge.pendingFor(a.id);
  const set = (id, state) => {
    const item = bridge.queue.get(id);
    item.state = state;
    bridge.ledger.record({ ...item, direction: "sent" });
  };
  set(rows[0].id, "sending");
  set(rows[1].id, "blocked");
  set(rows[2].id, "blocked");
  fs.writeFileSync(files[2], "new version");
  bridge.pause(rows[3].id, true);
  phone = b.id;
  bridge.enqueue([files[0]]);
  const other = bridge.pendingFor(phone)[0];
  set(other.id, "interrupted");
  bridge = open();
  assert.throws(() => bridge.retryInterrupted(a.id), /original phone/);
  phone = a.id;
  assert.equal(bridge.pendingFor(phone).length, 12);
  assert.equal(bridge.pendingFor(phone)[0].state, "interrupted");
  assert.deepEqual(bridge.retryInterrupted(phone), { retried: 2, skipped: 1 });
  bridge = open();
  assert.deepEqual(
    bridge
      .pendingFor(phone)
      .slice(0, 4)
      .map((x) => x.state),
    ["queued", "queued", "blocked", "paused"],
  );
  assert.equal(bridge.pendingFor(b.id)[0].state, "interrupted");
  assert.equal(bridge.queue.size, 13);
});
test("recover the final block across both crash points without acknowledging a short copy", async (t) => {
  const root = fixture(t);
  let bridge = createBridge(root);
  const peer = bridge.profiles.pair({ id: "alpha", name: "A" });
  const server = http.createServer((req, res) => bridge.handle(req, res));
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  t.after(() => server.close());
  const init = (id) =>
    fetch("http://127.0.0.1:" + server.address().port + "/native/uploads", {
      method: "POST",
      headers: { Authorization: "Bearer " + peer.token },
      body: JSON.stringify({ id, name: "note.txt", size: 4 }),
    });
  for (const phase of ["staged", "renamed", "short", "missing"]) {
    const id = randomUUID();
    assert.equal((await init(id)).status, 200);
    const job = bridge.ledger.uploads.get(id);
    fs.writeFileSync(job.temp, phase === "short" ? "hi" : "test");
    if (phase === "renamed") fs.renameSync(job.temp, job.file);
    if (phase === "missing") fs.unlinkSync(job.temp);
    bridge = createBridge(root);
    const result = await init(id);
    if (phase === "missing") {
      assert.equal(result.status, 409);
      continue;
    }
    if (phase === "short") {
      assert.deepEqual(await result.json(), { offset: 2, complete: false });
      continue;
    }
    assert.deepEqual(await result.json(), { offset: 4, complete: true });
    assert.equal(fs.readFileSync(job.file, "utf8"), "test");
    assert.equal(bridge.ledger.find(id).state, "complete");
  }
});
