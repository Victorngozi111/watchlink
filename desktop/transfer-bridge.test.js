const { test } = require("node:test");
const assert = require("node:assert/strict");
const http = require("node:http");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const { createBridge } = require("./transfer-bridge");

test("native bridge authenticates, preserves binary files, sanitizes names, and acknowledges downloads", async () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "watchlink-bridge-"));
  const events = [];
  const bridge = createBridge(root, (event) => events.push(event));
  const server = http.createServer(async (req, res) => {
    if (!(await bridge.handle(req, res))) {
      res.writeHead(404);
      res.end();
    }
  });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const base = "http://127.0.0.1:" + server.address().port;
  const headers = { Authorization: "Bearer " + bridge.token };
  try {
    assert.equal((await fetch(base + "/native/inbox")).status, 401);
    assert.equal(
      (
        await fetch(base + "/native/inbox", {
          headers: { Authorization: "Bearer wrong" },
        })
      ).status,
      401,
    );
    assert.equal(
      (await fetch(base + "/native/screen", { headers })).status,
      404,
    );
    const binary = Buffer.from([0, 255, 128, 1, 10, 13, 0]);
    const upload = await fetch(
      base + "/native/upload?name=" + encodeURIComponent("../../photo.apk"),
      { method: "POST", headers, body: binary },
    );
    assert.equal(upload.status, 200);
    const received = fs.readdirSync(bridge.received);
    assert.equal(received.length, 1);
    assert.match(received[0], /-photo\.apk$/);
    assert.deepEqual(
      fs.readFileSync(path.join(bridge.received, received[0])),
      binary,
    );
    assert.equal(
      events.some(
        (event) => event.state === "receiving" && event.name === "photo.apk",
      ),
      true,
    );
    assert.equal(
      events.some(
        (event) => event.state === "complete" && event.bytes === binary.length,
      ),
      true,
    );
    assert.equal(bridge.receivedFiles()[0].name, received[0]);
    const source = path.join(root, "document.pdf");
    fs.writeFileSync(source, binary);
    assert.equal(bridge.enqueue([source]).count, 1);
    const inbox = await (
      await fetch(base + "/native/inbox", { headers })
    ).json();
    assert.equal(inbox[0].name, "document.pdf");
    assert.equal(inbox[0].size, binary.length);
    assert.equal("file" in inbox[0], false);
    const download = await fetch(base + "/native/file?id=" + inbox[0].id, {
      headers,
    });
    assert.deepEqual(Buffer.from(await download.arrayBuffer()), binary);
    await fetch(base + "/native/ack?id=" + inbox[0].id, {
      method: "POST",
      headers,
    });
    assert.deepEqual(
      await (await fetch(base + "/native/inbox", { headers })).json(),
      [],
    );
    assert.equal(
      (await fetch(base + "/native/file?id=missing", { headers })).status,
      404,
    );
    bridge.enqueueText("https://example.com/\nMessage from laptop");
    const texts = await (
      await fetch(base + "/native/inbox", { headers })
    ).json();
    assert.equal(texts[0].name, "Shared text.txt");
    const textFile = [...bridge.queue.values()][0].file;
    assert.equal(
      await (
        await fetch(base + "/native/file?id=" + texts[0].id, { headers })
      ).text(),
      "https://example.com/\nMessage from laptop",
    );
    await fetch(base + "/native/ack?id=" + texts[0].id, {
      method: "POST",
      headers,
    });
    assert.equal(fs.existsSync(textFile), false);
    assert.equal(createBridge(root).token, bridge.token);
    assert.throws(() => bridge.enqueue([root]), /Choose files/);
  } finally {
    await new Promise((resolve) => server.close(resolve));
    // Only the exact temporary directory created above is removed.
    assert.equal(path.dirname(path.resolve(root)), path.resolve(os.tmpdir()));
    assert.match(path.basename(root), /^watchlink-bridge-/);
    fs.rmSync(root, { recursive: true, force: true });
  }
});
