const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs"),
  path = require("node:path"),
  os = require("node:os"),
  https = require("node:https"),
  crypto = require("node:crypto");
const { startLink } = require("./network");
const { createBridge } = require("./transfer-bridge");

test("Queued files stay with the original phone after a disconnect and restart", (t) => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "watchlink-routing-"));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  const first = createBridge(root);
  const phone = first.profiles.pair({ name: "One" });
  first.enqueueText("Private note");
  first.profiles.pair({ name: "Two" });
  first.profiles.forget(phone.id);
  const restarted = createBridge(root);
  assert.equal([...restarted.queue.values()][0].target, phone.id);
});
test("Pairing requires approval. Revoking the phone stops future requests", async (t) => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "watchlink-test-"));
  let approval = false;
  const link = await startLink(root, async () => approval, {
    host: "127.0.0.1",
    port: 0,
    discover: false,
  });
  t.after(() => {
    link.close();
    fs.rmSync(root, { recursive: true, force: true });
  });
  const { cert } = JSON.parse(
    fs.readFileSync(path.join(root, ".watchlink-private/local-tls.json")),
  );
  function request(route, body, token = "") {
    return new Promise((resolve, reject) => {
      const req = https.request(
        {
          hostname: "127.0.0.1",
          port: link.server.address().port,
          servername: "watchlink.local",
          ca: cert,
          path: route,
          method: body ? "POST" : "GET",
          headers: { authorization: "Bearer " + token },
        },
        (res) => {
          let raw = "";
          res.on("data", (b) => (raw += b));
          res.on("end", () =>
            resolve({ code: res.statusCode, body: JSON.parse(raw) }),
          );
        },
      );
      req.on("error", reject);
      req.end(body ? JSON.stringify(body) : undefined);
    });
  }
  const info = {
    id: crypto.randomUUID(),
    name: "Test phone",
    code: link.discovery.pairingCode().code,
  };
  assert.equal((await request("/native/pair", info)).code, 403);
  approval = true;
  const result = await request("/native/pair", info);
  assert.equal(result.code, 200);
  const { token } = result.body;
  link.bridge.enqueueText("Meeting notes");
  const inbox = await request("/native/inbox", null, token);
  assert.equal(inbox.code, 200);
  assert.equal(inbox.body.length, 1);
  const image="iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=";
  const phone=link.selected().id;
  assert.equal((await request("/native/clip",{action:"send",image},token)).code,200);
  assert.deepEqual(link.bridge.clips.read(phone,"laptop"),{image});
  link.bridge.clips.send(phone,"phone",{image});
  assert.deepEqual((await request("/native/clip",{action:"read"},token)).body,{image});
  const requests=[];
  link.bridge.clips.request=async (peer,mode,valid)=>{
    assert(valid());
    requests.push(mode);
    return {screen:"idle",message:"Declined"};
  };
  for(const mode of ["mirror","record"]){
    const reply=await request("/native/screen-request",{mode},token);
    assert.equal(reply.code,200);
    assert.equal(reply.body.message,"Declined");
  }
  assert.deepEqual(requests,["mirror","record"]);
  assert.equal((await request("/native/screen-request",{mode:"other"},token)).code,403);
  link.bridge.clips.laptopSession=async (peer,data,valid)=>{
    assert.equal(peer.id,phone);
    assert.equal(data.action,"start");
    assert.equal(valid(),true);
    return {id:"approved-session"};
  };
  assert.equal((await request("/native/laptop-session",{action:"start"})).code,401);
  assert.deepEqual((await request("/native/laptop-session",{action:"start"},token)).body,{id:"approved-session"});
  link.bridge.profiles.forget(info.id);
  assert.equal((await request("/native/laptop-session",{action:"start"},token)).code,401);
  assert.equal((await request("/native/inbox", null, token)).code, 401);
});
