const fs = require("fs");
const path = require("path");
function durableState(file, initial) {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  let state;
  try {
    state = JSON.parse(fs.readFileSync(file, "utf8"));
  } catch (error) {
    if (error.code !== "ENOENT")
      throw new Error("Cannot read saved WatchLink data: " + file);
    state = initial;
  }
  function save() {
    const temp = file + ".tmp";
    fs.writeFileSync(temp, JSON.stringify(state));
    fs.renameSync(temp, file);
  }
  return { state, save };
}
module.exports = { durableState };
