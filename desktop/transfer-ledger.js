const path = require("path");
const { durableState } = require("./durable-state");
function createLedger(root) {
  const db = durableState(
    path.join(root, ".watchlink-private", "transfers.json"),
    { history: [], queue: [], uploads: [] },
  );
  const queue = new Map(db.state.queue.map((item) => [item.id, item]));
  const uploads = new Map(db.state.uploads.map((item) => [item.id, item]));
  function save() {
    db.state.queue = [...queue.values()];
    db.state.uploads = [...uploads.values()].slice(-1000);
    db.save();
  }
  function record(item) {
    let row = db.state.history.find((row) => row.id === item.id);
    if (!row) {
      row = { id: item.id, created: Date.now() };
      db.state.history.unshift(row);
    }
    Object.assign(row, item, { updated: Date.now() });
    db.state.history = db.state.history.slice(0, 1000);
    save();
    return row;
  }
  return {
    queue,
    uploads,
    save,
    record,
    history: () => db.state.history,
    find: (id) => db.state.history.find((row) => row.id === id),
  };
}
module.exports = { createLedger };
