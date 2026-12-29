const fs = require("fs");
const path = require("path");
const { pipeline } = require("stream/promises");
const { Transform } = require("stream");
const LIMIT = 2 * 1024 ** 3,
  CHUNK = 1024 * 1024;
const safeName = (name) =>
  path
    .basename(String(name || "shared-file"))
    .replace(/[<>:"/\\|?*\x00-\x1f]/g, "_")
    .slice(0, 160)
    .replace(/[. ]+$/, "") || "shared-file";
const { digest } = require("./exchange");
async function bodyJson(req, limit = 8192) {
  const chunks = [];
  let bytes = 0;
  for await (const chunk of req) {
    bytes += chunk.length;
    if (bytes > limit) throw new Error("Request too large");
    chunks.push(chunk);
  }
  return JSON.parse(Buffer.concat(chunks).toString("utf8"));
}
function resumableTransfers(root, ledger, notify) {
  const privateDir = path.join(root, ".watchlink-private"),
    received = path.join(root, "Received"),
    locks = new Set();
  const json = (res, code, value) => {
    res.writeHead(code, { "Content-Type": "application/json" });
    res.end(JSON.stringify(value));
  };
  const offset = (job) =>
    job.complete
      ? job.size
      : fs.existsSync(job.temp)
        ? fs.statSync(job.temp).size
        : 0;
  async function handle(req, res, url, owner, aliases = []) {
    if (url.pathname === "/native/uploads" && req.method === "POST") {
      const info = await bodyJson(req);
      if (
        !/^[a-f0-9-]{36}$/.test(info.id) ||
        !Number.isSafeInteger(info.size) ||
        info.size < 0 ||
        info.size > LIMIT
      ) {
        json(res, 400, { error: "Invalid transfer" });
        return true;
      }
      let job = ledger.uploads.get(info.id);
      if (job && job.owner !== owner && aliases.includes(job.owner)) {
        job.owner = owner;
        ledger.save();
      }
      if (
        job &&
        (job.owner !== owner ||
          job.size !== info.size ||
          job.name !== safeName(info.name))
      ) {
        json(res, 409, { error: "Transfer identity changed" });
        return true;
      }
      if (info.sha256 !== undefined && !/^[a-f0-9]{64}$/.test(info.sha256)) {
        json(res, 400, { error: "Invalid checksum" });
        return true;
      }
      if (job?.sha256 && job.sha256 !== info.sha256) {
        json(res, 409, { error: "File changed" });
        return true;
      }
      if (job && !job.sha256 && info.sha256) {
        job.sha256 = info.sha256;
        ledger.save();
      }
      if (!job && info.sha256) {
        const existing = [...ledger.uploads.values()].find(
          (x) =>
            x.complete &&
            x.owner === owner &&
            x.name === safeName(info.name) &&
            x.sha256 === info.sha256 &&
            x.size === info.size &&
            fs.existsSync(x.file),
        );
        if (existing && (await digest(existing.file)) === info.sha256) {
          json(res, 200, {
            complete: true,
            offset: info.size,
            duplicate: true,
            sha256: info.sha256,
          });
          return true;
        }
      }
      if (!job) {
        job = {
          sha256: info.sha256,
          id: info.id,
          owner,
          name: safeName(info.name),
          size: info.size,
          temp: path.join(privateDir, info.id + ".resume"),
          file: path.join(received, info.id + "-" + safeName(info.name)),
          complete: false,
        };
        fs.writeFileSync(job.temp, Buffer.alloc(0), { flag: "wx" });
        ledger.uploads.set(job.id, job);
        ledger.record({
          id: job.id,
          direction: "received",
          name: job.name,
          size: job.size,
          file: job.file,
          state: "waiting",
          bytes: 0,
        });
      }
      // A crash can leave the last block on disk before the ledger is saved.
      // Only acknowledge a full file, never a missing or partial staging file.
      if (locks.has(job.id)) {
        json(res, 409, {
          error: "Still writing the previous block. Retry shortly.",
        });
        return true;
      }
      if (!job.complete) {
        const staged = fs.existsSync(job.temp);
        const location = staged ? job.temp : job.file;
        const stat = fs.statSync(location, { throwIfNoEntry: false });
        if (
          !stat?.isFile() ||
          stat.size > job.size ||
          (!staged && stat.size !== job.size)
        ) {
          json(res, 409, {
            error: "Incomplete local file. Send a fresh copy.",
          });
          return true;
        }
        if (stat.size === job.size) {
          if (job.sha256 && (await digest(location)) !== job.sha256) {
            if (staged) fs.truncateSync(job.temp, 0);
            json(res, 409, { error: "Incomplete copy. Retry." });
            return true;
          }
          if (staged) fs.renameSync(job.temp, job.file);
          job.complete = true;
          ledger.record({
            ...job,
            direction: "received",
            state: "complete",
            bytes: job.size,
          });
        }
      }
      json(res, 200, {
        offset: offset(job),
        complete: job.complete,
        sha256: job.sha256,
      });
      return true;
    }
    const match = url.pathname.match(/^\/native\/uploads\/([a-f0-9-]{36})$/);
    if (!match || req.method !== "PUT") return false;
    const job = ledger.uploads.get(match[1]);
    if (job && job.owner !== owner && aliases.includes(job.owner)) {
      job.owner = owner;
      ledger.save();
    }
    if (!job || job.owner !== owner) {
      json(res, 404, { error: "Transfer not found" });
      return true;
    }
    if (job.complete) {
      json(res, 200, { offset: job.size, complete: true });
      return true;
    }
    const start = Number(url.searchParams.get("offset")),
      length = Number(req.headers["content-length"]),
      current = offset(job);
    if (locks.has(job.id) || start !== current) {
      json(res, 409, { offset: current, error: "Resume from server offset" });
      return true;
    }
    if (
      !Number.isSafeInteger(length) ||
      length <= 0 ||
      length > CHUNK ||
      current + length > job.size
    ) {
      json(res, 413, { error: "Invalid chunk size" });
      return true;
    }
    locks.add(job.id);
    let bytes = 0,
      last = 0;
    try {
      await pipeline(
        req,
        new Transform({
          transform(chunk, enc, cb) {
            bytes += chunk.length;
            if (bytes > length) {
              cb(new Error("Chunk exceeds declared size"));
              return;
            }
            const now = Date.now();
            if (now - last > 150) {
              notify({
                type: "transfer",
                state: "receiving",
                name: job.name,
                bytes: current + bytes,
                total: job.size,
              });
              last = now;
            }
            cb(null, chunk);
          },
        }),
        fs.createWriteStream(job.temp, { flags: "a" }),
      );
      if (bytes !== length) throw new Error("Incomplete chunk");
      const done = current + bytes;
      if (done === job.size) {
        if (job.sha256 && (await digest(job.temp)) !== job.sha256) {
          fs.truncateSync(job.temp, 0);
          ledger.record({ id: job.id, state: "interrupted", bytes: 0 });
          json(res, 409, { error: "File mismatch. Retry." });
          return true;
        }
        fs.renameSync(job.temp, job.file);
        job.complete = true;
      }
      ledger.record({
        id: job.id,
        direction: "received",
        name: job.name,
        size: job.size,
        file: job.file,
        state: job.complete ? "complete" : "receiving",
        bytes: done,
      });
      notify({
        type: "transfer",
        state: job.complete ? "complete" : "receiving",
        name: job.name,
        bytes: done,
        total: job.size,
      });
      json(res, 200, { offset: done, complete: job.complete });
    } catch (error) {
      if (fs.existsSync(job.temp)) fs.truncateSync(job.temp, current);
      ledger.record({
        id: job.id,
        state: "interrupted",
        bytes: current,
        error: error.message,
      });
      throw error;
    } finally {
      locks.delete(job.id);
    }
    return true;
  }
  return { handle };
}
module.exports = { resumableTransfers, bodyJson, safeName };
