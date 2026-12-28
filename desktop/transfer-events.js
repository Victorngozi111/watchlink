// One held request wakes immediately for newly queued files; idle phones do not poll rapidly.
function createTransferEvents(queue, json, timeoutMs = 25000) {
  let revision = Date.now();
  const waiters = new Set(),
    seen = new Map();
  const eligible = (item, peer) =>
    (!item.target || item.target === peer) &&
    !["paused", "blocked"].includes(item.state);
  const state = (peer) => ({
    revision,
    count: [...queue.values()].filter((item) => eligible(item, peer)).length,
  });
  function changed() {
    revision++;
    for (const wake of [...waiters]) wake();
  }
  async function wait(req, res, url, peer) {
    const key = peer || "legacy";
    seen.set(key, Date.now());
    const current = state(peer);
    if (current.count || Number(url.searchParams.get("after")) !== revision) {
      json(res, 200, current);
      return;
    }
    if (waiters.size >= 32) {
      json(res, 429, { error: "Too many waiting connections" });
      return;
    }
    await new Promise((resolve) => {
      let timer,
        finished = false;
      const finish = () => {
        if (finished) return;
        finished = true;
        clearTimeout(timer);
        waiters.delete(finish);
        res.off("close", closed);
        if (!res.destroyed) json(res, 200, state(peer));
        resolve();
      };
      const closed = () => {
        if (finished) return;
        finished = true;
        clearTimeout(timer);
        waiters.delete(finish);
        resolve();
      };
      waiters.add(finish);
      res.once("close", closed);
      timer = setTimeout(finish, timeoutMs);
    });
  }
  return {
    wait,
    changed,
    online: (peer) => Date.now() - (seen.get(peer || "legacy") || 0) < 65000,
  };
}
module.exports = { createTransferEvents };
