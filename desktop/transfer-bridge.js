const { digest, clipboardBox } = require("./exchange");
const fs = require("fs");
const path = require("path");
const crypto = require("crypto");
const { pipeline } = require("stream/promises");
const { Transform } = require("stream");
const LIMIT = 2 * 1024 ** 3;
const { createLedger } = require("./transfer-ledger");
const { createProfiles } = require("./device-profiles");
const { resumableTransfers, bodyJson } = require("./resumable-transfers");
const { createTransferEvents } = require("./transfer-events");
function createBridge(root, notify = () => {}, controls = {}) {
  const privateDir = path.join(root, ".watchlink-private");
  const received = path.join(root, "Received");
  fs.mkdirSync(privateDir, { recursive: true });
  fs.mkdirSync(received, { recursive: true });
  const secretFile = path.join(privateDir, "companion-token");
  let token;
  try {
    token = fs.readFileSync(secretFile, "utf8").trim();
  } catch {}
  if (!/^[a-f0-9]{64}$/.test(token || "")) {
    token = crypto.randomBytes(32).toString("hex");
    fs.writeFileSync(secretFile, token);
  }
  const ledger = createLedger(root),
    queue = ledger.queue,
    profiles = createProfiles(root);
  for (const entry of fs.readdirSync(received, { withFileTypes: true })) {
    const file = path.join(received, entry.name);
    if (entry.isFile() && !ledger.history().some((row) => row.file === file)) {
      const stat = fs.statSync(file);
      ledger.record({
        id: crypto.randomUUID(),
        name: entry.name,
        file,
        size: stat.size,
        bytes: stat.size,
        direction: "received",
        state: "complete",
        created: stat.mtimeMs,
      });
    }
  }
  const resumed = resumableTransfers(root, ledger, notify);
  const clips = clipboardBox();
  const json = (res, code, body) => {
    res.writeHead(code, { "Content-Type": "application/json" });
    res.end(JSON.stringify(body));
  };
  const events = createTransferEvents(queue, json);
  function selected() {
    const peers = profiles.list(),
      preferred = controls.activeProfile ? controls.activeProfile() : null;
    return peers.some((p) => p.id === preferred)
      ? preferred
      : peers.length === 1
        ? peers[0].id
        : null;
  }
  function assignUnbound(id) {
    if (!profiles.list().some((p) => p.id === id))
      throw new Error("Select a paired phone first");
    for (const item of queue.values())
      if (!item.target) {
        item.target = id;
        ledger.record({ ...item, direction: "sent" });
      }
    events.changed();
  }
  if (profiles.list().length === 1) assignUnbound(profiles.list()[0].id);
  // A repeated drop or retry refers to the same pending delivery.
  const pendingKeys = new Set();
  for (const item of queue.values()) {
    if (item.state === "sending") {
      item.state = "interrupted";
      ledger.record({ ...item, direction: "sent" });
    }
    const key = JSON.stringify([
      item.target,
      path.resolve(item.file),
      item.size,
      item.mtime,
    ]);
    if (pendingKeys.has(key)) {
      queue.delete(item.id);
      ledger.record({ id: item.id, state: "superseded" });
    } else pendingKeys.add(key);
  }
  function enqueue(paths) {
    let count = 0;
    for (const file of paths) {
      const stat = fs.statSync(file);
      if (!stat.isFile() || stat.size > LIMIT)
        throw new Error("Choose files smaller than 2 GB.");
      const id = crypto.randomUUID();
      const target = selected();
      if (!target && profiles.list().length > 1)
        throw new Error("Choose a device in Devices first.");
      const existing = [...queue.values()].find(
        (item) =>
          item.target === (target || null) &&
          path.resolve(item.file) === path.resolve(file) &&
          item.size === stat.size &&
          item.mtime === stat.mtimeMs,
      );
      if (existing) {
        if (["paused", "blocked", "interrupted"].includes(existing.state))
          pause(existing.id, false);
        count++;
        continue;
      }
      for (const old of queue.values())
        if (
          old.target === (target || null) &&
          path.resolve(old.file) === path.resolve(file)
        ) {
          queue.delete(old.id);
          ledger.record({ id: old.id, state: "superseded" });
        }
      const item = {
        id,
        name: path.basename(file),
        size: stat.size,
        mtime: stat.mtimeMs,
        file,
        state: "queued",
        target: target || profiles.list()[0]?.id || null,
      };
      queue.set(id, item);
      ledger.record({ ...item, direction: "sent", bytes: 0 });
      count++;
    }
    events.changed();
    notify("Sending " + count + " file(s) when the phone is connected.");
    return { count };
  }
  function enqueueText(text) {
    if (
      typeof text !== "string" ||
      !text.trim() ||
      Buffer.byteLength(text) > 1024 * 1024
    )
      throw new Error("Enter up to 1 MB of text.");
    const file = path.join(
      privateDir,
      crypto.randomUUID() + "-Shared text.txt",
    );
    fs.writeFileSync(file, text);
    const result = enqueue([file]);
    const item = [...queue.values()].find((item) => item.file === file);
    item.name = "Shared text.txt";
    item.temporary = true;
    ledger.save();
    return result;
  }
  async function handle(req, res) {
    const url = new URL(req.url, "https://watchlink.local");
    if (!url.pathname.startsWith("/native/")) return false;
    if (
      url.pathname === "/native/pair" &&
      req.method === "POST" &&
      controls.pair
    ) {
      try {
        const info = await bodyJson(req);
        json(
          res,
          200,
          await controls.pair(
            info,
            (req.socket.remoteAddress || "").replace("::ffff:", ""),
          ),
        );
      } catch (error) {
        json(res, 403, { error: error.message });
      }
      return true;
    }
    const supplied = Buffer.from(
      (req.headers.authorization || "").replace(/^Bearer /, ""),
    );
    const expected = Buffer.from(token);
    const suppliedText = supplied.toString(),
      peer = profiles.byToken(suppliedText);
    if (
      !peer &&
      (supplied.length !== expected.length ||
        !crypto.timingSafeEqual(supplied, expected))
    ) {
      json(res, 401, { error: "Pair this phone with WatchLink first." });
      return true;
    }
    try {
      const ip = (req.socket.remoteAddress || "").replace("::ffff:", "");
      if (url.pathname === "/native/hello" && req.method === "POST") {
        const info = await bodyJson(req);
        const saved = profiles.hello(suppliedText, info, ip);
        json(res, 200, {
          ...(controls.identity ? controls.identity() : {}),
          token: saved.token,
          profileId: saved.id,
        });
        return true;
      }
      if (url.pathname === "/native/events" && req.method === "GET") {
        if (peer && peer.id === selected())
          controls.onPhoneOnline?.(peer.id, ip);
        await events.wait(req, res, url, peer?.id);
        return true;
      }
      if (url.pathname === "/native/laptop-session" && req.method === "POST") {
        const permitted = () => !!peer && peer.id === selected() &&
          profiles.byToken(suppliedText)?.id === peer.id && !res.destroyed;
        if (!permitted() || !clips.laptopSession) {
          json(res, 403, { error: "Select this paired phone on the laptop first." });
          return true;
        }
        const data = await bodyJson(req, 4096);
        json(res, 200, await clips.laptopSession(peer, data, permitted));
        return true;
      }
      if(peer && url.pathname==="/native/screen-request" && req.method==="POST"){
        const {mode}=await bodyJson(req,512);
        if(peer.id!==selected() || !clips.request || !["mirror","record"].includes(mode)){
          json(res,403,{error:"Select this phone on the laptop first."});return true;
        }
        json(res,200,await clips.request(peer,mode,()=>!res.destroyed && selected()===peer.id));return true;
      }
      if (peer && url.pathname === "/native/clip" && req.method === "POST") {
        const data = await bodyJson(req, 10*1024*1024);
        if (data.action === "sync" && clips.exchange) {
          json(res,200,clips.exchange(peer.id,data));
        } else if (data.action === "send") {
          clips.send(peer.id, "laptop", data.image?{image:data.image}:data.text);
          json(res, 200, { ok: true });
        } else if (data.action === "read")
          {const v=clips.read(peer.id,"phone");json(res,200,typeof v==="string"?{text:v}:v);}
        else json(res, 400, { error: "Choose send or read" });
        return true;
      }
      if (peer && url.pathname === "/native/digest" && req.method === "POST") {
        const { id } = await bodyJson(req);
        const item = queue.get(id);
        if (!item || item.target !== peer.id)
          json(res, 404, { error: "File unavailable" });
        else {
          const hash = await digest(item.file);
          if (queue.get(id) !== item || !profiles.byToken(suppliedText))
            json(res, 409, { error: "Transfer changed" });
          else json(res, 200, { sha256: hash });
        }
        return true;
      }
      const tokenOwner = crypto
        .createHash("sha256")
        .update(suppliedText)
        .digest("hex");
      const aliases = [tokenOwner];
      if (peer && profiles.list().length === 1)
        aliases.push(crypto.createHash("sha256").update(token).digest("hex"));
      if (
        await resumed.handle(
          req,
          res,
          url,
          peer ? "device:" + peer.id : tokenOwner,
          aliases,
        )
      )
        return true;
      if (req.method === "GET" && url.pathname === "/native/inbox") {
        json(
          res,
          200,
          [...queue.values()]
            .filter((item) => !item.target || item.target === peer?.id)
            .map(({ id, name, size, state }) => ({ id, name, size, state })),
        );
      } else if (req.method === "GET" && url.pathname === "/native/file") {
        const item = queue.get(url.searchParams.get("id"));
        if (!item) {
          json(res, 404, { error: "File is no longer queued." });
          return true;
        }
        if (item.target && item.target !== peer?.id) {
          json(res, 403, { error: "This file belongs to another device" });
          return true;
        }
        if (item.state === "paused") {
          json(res, 423, { error: "Paused on laptop" });
          return true;
        }
        if (!fs.existsSync(item.file)) {
          json(res, 404, {
            error: "Source file is unavailable. Send it again.",
          });
          return true;
        }
        const stat = fs.statSync(item.file);
        if (
          stat.size !== item.size ||
          (item.mtime && stat.mtimeMs !== item.mtime)
        ) {
          json(res, 409, { error: "Source file changed. Queue it again." });
          return true;
        }
        const range = req.headers.range,
          match = range && /^bytes=(\d+)-$/.exec(range),
          start = match ? Number(match[1]) : 0;
        if (
          (range && !match) ||
          start < 0 ||
          (start >= item.size && start !== 0)
        ) {
          res.writeHead(416, { "Content-Range": "bytes */" + item.size });
          res.end();
          return true;
        }
        const headers = {
          "Content-Type": "application/octet-stream",
          "Content-Length": item.size - start,
          "Accept-Ranges": "bytes",
          ETag: '"' + item.id + '"',
        };
        if (match)
          headers["Content-Range"] =
            `bytes ${start}-${item.size - 1}/${item.size}`;
        res.writeHead(match ? 206 : 200, headers);
        let bytes = start,
          last = 0;
        item.state = "sending";
        ledger.record({ ...item, direction: "sent", bytes });
        notify({
          type: "transfer",
          direction: "sent",
          state: "sending",
          id: item.id,
          name: item.name,
          bytes,
          total: item.size,
        });
        try {
          await pipeline(
            fs.createReadStream(item.file, { start }),
            new Transform({
              transform(chunk, enc, cb) {
                const deliver = () => {
                  if (res.destroyed) cb(new Error("Connection closed"));
                  else if (item.state === "paused") setTimeout(deliver, 150);
                  else {
                    bytes += chunk.length;
                    const now = Date.now();
                    if (now - last >= 150) {
                      notify({
                        type: "transfer",
                        direction: "sent",
                        state: "sending",
                        id: item.id,
                        name: item.name,
                        bytes,
                        total: item.size,
                      });
                      last = now;
                    }
                    cb(null, chunk);
                  }
                };
                deliver();
              },
            }),
            res,
          );
          if (queue.get(item.id) === item) {
            item.state = "awaiting confirmation";
            ledger.record({ ...item, direction: "sent", bytes });
          }
        } catch (error) {
          if (queue.get(item.id) === item) {
            if (item.state !== "paused") item.state = "interrupted";
            ledger.record({
              ...item,
              direction: "sent",
              bytes,
              error: error.message,
            });
            notify({
              type: "transfer",
              direction: "sent",
              state: "interrupted",
              id: item.id,
              name: item.name,
              bytes,
              total: item.size,
            });
          }
          throw error;
        }
      } else if (req.method === "POST" && url.pathname === "/native/hold") {
        const item = queue.get(url.searchParams.get("id"));
        if (!item || (item.target && item.target !== peer?.id)) {
          json(res, 404, { error: "Transfer not found" });
          return true;
        }
        const info = await bodyJson(req);
        item.state = "blocked";
        item.error = String(info.error || "Phone needs attention").slice(
          0,
          200,
        );
        ledger.record({ ...item, direction: "sent" });
        events.changed();
        notify({
          type: "transfer",
          direction: "sent",
          state: "blocked",
          id: item.id,
          name: item.name,
          error: item.error,
          bytes: 0,
          total: item.size,
        });
        json(res, 200, { ok: true });
      } else if (req.method === "POST" && url.pathname === "/native/ack") {
        const item = queue.get(url.searchParams.get("id"));
        if (item && item.target && item.target !== peer?.id) {
          json(res, 403, { error: "Wrong device" });
          return true;
        }
        if (item)
          ledger.record({
            ...item,
            direction: "sent",
            state: "complete",
            bytes: item.size,
          });
        if (item && item.temporary) {
          try {
            fs.unlinkSync(item.file);
          } catch {}
        }
        queue.delete(url.searchParams.get("id"));
        ledger.save();
        events.changed();
        if (item)
          notify({
            type: "transfer",
            direction: "sent",
            state: "complete",
            id: item.id,
            name: item.name,
            bytes: item.size,
            total: item.size,
          });
        json(res, 200, { ok: true });
      } else if (req.method === "POST" && url.pathname === "/native/upload") {
        const name =
          path
            .basename(url.searchParams.get("name") || "shared-file")
            .replace(/[<>:"/\\|?*\x00-\x1f]/g, "_")
            .slice(0, 160)
            .replace(/[. ]+$/, "") || "shared-file";
        const expectedSize = Number(req.headers["content-length"]);
        if (
          !Number.isSafeInteger(expectedSize) ||
          expectedSize < 0 ||
          expectedSize > LIMIT
        ) {
          json(res, 413, {
            error: "A known file size up to 2 GB is required.",
          });
          return true;
        }
        const id = crypto.randomUUID();
        const dest = path.join(received, id.slice(0, 8) + "-" + name);
        const temp = path.join(privateDir, id + ".partial");
        let bytes = 0,
          lastProgress = 0;
        notify({
          type: "transfer",
          state: "receiving",
          name,
          bytes: 0,
          total: expectedSize,
        });
        try {
          await pipeline(
            req,
            new Transform({
              transform(chunk, enc, cb) {
                bytes += chunk.length;
                const now = Date.now();
                if (now - lastProgress >= 150) {
                  notify({
                    type: "transfer",
                    state: "receiving",
                    name,
                    bytes,
                    total: expectedSize,
                  });
                  lastProgress = now;
                }
                cb(bytes > LIMIT ? new Error("File too large") : null, chunk);
              },
            }),
            fs.createWriteStream(temp, { flags: "wx" }),
          );
          if (bytes !== expectedSize) throw new Error("Incomplete file");
          fs.renameSync(temp, dest);
          ledger.record({
            id,
            direction: "received",
            name,
            file: dest,
            size: bytes,
            bytes,
            state: "complete",
          });
          notify({
            type: "transfer",
            state: "complete",
            name,
            bytes,
            total: expectedSize,
          });
          notify("Received: " + name);
          json(res, 200, { ok: true, name });
        } catch (e) {
          notify({
            type: "transfer",
            state: "failed",
            name,
            bytes,
            total: expectedSize,
          });
          try {
            fs.unlinkSync(temp);
          } catch {}
          throw e;
        }
      } else json(res, 404, { error: "Unknown endpoint" });
    } catch (e) {
      if (!res.headersSent) json(res, 500, { error: e.message });
      else res.destroy();
    }
    return true;
  }
  function receivedFiles() {
    return fs
      .readdirSync(received, { withFileTypes: true })
      .filter((entry) => entry.isFile())
      .map((entry) => {
        const stat = fs.statSync(path.join(received, entry.name));
        return { name: entry.name, size: stat.size, modified: stat.mtimeMs };
      })
      .sort((a, b) => b.modified - a.modified)
      .slice(0, 20);
  }
  function pause(id, paused) {
    const item = queue.get(id);
    if (!item) throw new Error("Transfer is not queued");
    item.state = paused ? "paused" : "queued";
    delete item.error;
    ledger.record({ ...item, direction: "sent" });
    events.changed();
  }
  function retry(id) {
    const item = ledger.find(id);
    if (!item || item.direction !== "sent" || !fs.existsSync(item.file))
      throw new Error("The original file is unavailable");
    const active = queue.get(id);
    const stat = fs.statSync(item.file);
    if (
      active &&
      stat.size === active.size &&
      (!active.mtime || active.mtime === stat.mtimeMs)
    ) {
      pause(id, false);
      return { count: 1 };
    }
    if (active) {
      queue.delete(id);
      ledger.record({ id, state: "superseded" });
    }
    return enqueue([item.file]);
  }

  function pendingFor(phone) {
    if (!phone) return [];
    return [...queue.values()]
      .filter((item) => item.target === phone)
      .map(({ id, name, state, size }) => ({
        id,
        name,
        state,
        size,
        direction: "sent",
      }));
  }

  function retryInterrupted(phone) {
    if (!phone || phone !== selected())
      throw Error("Select the original phone first.");
    let retried = 0,
      skipped = 0;
    for (const item of queue.values()) {
      if (
        item.target !== phone ||
        !["interrupted", "blocked"].includes(item.state)
      )
        continue;
      // Never replace a partial copy with a different revision automatically.
      let stat;
      try {
        stat = fs.statSync(item.file);
      } catch {
        /* unavailable */
      }
      if (
        !stat?.isFile() ||
        stat.size !== item.size ||
        stat.mtimeMs !== item.mtime
      ) {
        skipped++;
        continue;
      }
      pause(item.id, false);
      retried++;
    }
    return { retried, skipped };
  }

  return {
    handle,
    enqueue,
    enqueueText,
    received,
    receivedFiles,
    token,
    queue,
    profiles,
    ledger,
    pause,
    retry,
    pendingFor,
    retryInterrupted,
    clips,
    assignUnbound,
    status: () => ({ online: events.online(selected()), pending: queue.size }),
  };
}
module.exports = { createBridge };
