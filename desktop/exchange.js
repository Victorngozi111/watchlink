const crypto = require("node:crypto");
const fs = require("node:fs");
const path = require("node:path");
const { pipeline } = require("node:stream/promises");
const yazl = require("yazl");

async function digest(file) {
  const hash = crypto.createHash("sha256");
  for await (const chunk of fs.createReadStream(file)) hash.update(chunk);
  return hash.digest("hex");
}

function clipboardBox(now = Date.now) {
  const entries = new Map();
  function key(peer, direction) {
    return JSON.stringify([peer, direction]);
  }
  function clear(id) {
    clearTimeout(entries.get(id)?.timer);
    entries.delete(id);
  }
  return {
    send(peer, direction, text) {
      if(peer && text?.image){require("./pictures").validate(text.image);text={image:text.image};}
      else if (
        !peer ||
        typeof text !== "string" ||
        !text.length ||
        Buffer.byteLength(text) > 32768
      )
        throw Error("Choose up to 32 KB of text");
      const id = key(peer, direction);
      clear(id);
      const timer = setTimeout(() => clear(id), 300000);
      timer.unref();
      entries.set(id, { text, timer, expires: now() + 300000 });
    },
    read(peer, direction) {
      const entry = entries.get(key(peer, direction));
      return entry && entry.expires > now() ? entry.text : "";
    },
    forget(peer) {
      for (const d of ["phone", "laptop"]) clear(key(peer, d));
    },
  };
}

async function zipFolder(folder, dest) {
  const archive = new yazl.ZipFile();
  let size = 0,
    count = 0;
  async function walk(dir, prefix) {
    for (const item of await fs.promises.readdir(dir, {
      withFileTypes: true,
    })) {
      if (item.isSymbolicLink())
        throw Error("Remove folder shortcuts or links first");
      if (
        item.name.startsWith(".") ||
        ["desktop.ini", "thumbs.db"].includes(item.name.toLowerCase())
      )
        continue;
      if (++count > 10000) throw Error("Choose a smaller folder");
      const src = path.join(dir, item.name),
        rel = prefix + item.name;
      if (item.isDirectory()) {
        archive.addEmptyDirectory(rel + "/");
        await walk(src, rel + "/");
      } else if (item.isFile()) {
        size += (await fs.promises.stat(src)).size;
        if (size > 2 * 1024 ** 3) throw Error("Choose a folder under 2 GiB");
        files.push([src, rel, { compress: false }]);
      }
    }
  }
  // Queue archive entries only after walking the entire tree.
  const files = [];
  await walk(folder, "");
  if (!files.length) throw Error("No visible files in this folder");
  archive.on("error", (error) => archive.outputStream.destroy(error));
  const done = pipeline(
    archive.outputStream,
    fs.createWriteStream(dest, { flags: "wx" }),
  );
  for (const args of files) archive.addFile(...args);
  archive.end();
  await done;
}
module.exports = { digest, clipboardBox, zipFolder };
