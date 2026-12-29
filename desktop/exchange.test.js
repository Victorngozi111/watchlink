const { test } = require("node:test");
const assert = require("node:assert/strict");
const { clipboardBox, zipFolder, digest } = require("./exchange");
const { qr } = require("./tools");
const fs = require("node:fs"),
  os = require("node:os"),
  path = require("node:path");
test("clipboard expires and is scoped to the phone and direction", () => {
  let time = 0;
  const box = clipboardBox(() => time);
  box.send("a", "phone", "sample");
  assert.equal(box.read("a", "phone"), "sample");
  assert.equal(box.read("a", "laptop"), "");
  assert.equal(box.read("b", "phone"), "");
  time += 300001;
  assert.equal(box.read("a", "phone"), "");
  assert.throws(() => box.send("a", "phone", "x".repeat(32769)));
});
test("pairing QR changes with the code", () => {
  const pin = "a".repeat(64);
  assert.notDeepEqual(qr(pin, "123456"), qr(pin, "654321"));
});
test("folder preserves nested paths and excludes dotfiles", async (t) => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "wl-zip-"));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  const src = path.join(root, "files"),
    dest = path.join(root, "out.zip");
  fs.mkdirSync(path.join(src, "inner"), { recursive: true });
  fs.writeFileSync(path.join(src, "inner", "test.txt"), "abc");
  fs.writeFileSync(path.join(src, ".private"), "secret");
  await zipFolder(src, dest);
  assert.match(fs.readFileSync(dest, "latin1"), /inner\/test.txt/);
  assert.doesNotMatch(fs.readFileSync(dest, "latin1"), /private/);
  assert.equal((await digest(dest)).length, 64);
});
test('PNG clip is scoped, expires and rejects oversized dimensions',()=>{
 let t=1;
 const box=clipboardBox(()=>t);
 const image='iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=';
 box.send('one','phone',{image});
 assert.deepEqual(box.read('one','phone'),{image});
 assert.equal(box.read('two','phone'),'');
 const raw=Buffer.from(image,'base64');raw.writeUInt32BE(99999,16);
 assert.throws(()=>box.send('one','phone',{image:raw.toString('base64')}));
 t+=300001;assert.equal(box.read('one','phone'),'');
});
