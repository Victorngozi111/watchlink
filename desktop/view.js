const el = (id) => document.getElementById(id);
let lastDevices, lastRows;
const api = window.watchlink;
function say(message) {
  el("notice").textContent = message || "";
}
async function action(name, value) {
  try {
    const result = await api.action(name, value);
    say(result);
    await refresh();
    return true;
  } catch (e) {
    say(e.message.split("Error: ").pop());
    return false;
  }
}
function draw(data) {
  const { devices, active, online, code, laptop, expires, recent } = data;
  el("laptop").textContent = laptop;
  el("identity").textContent = "Laptop ID " + data.displayId;
  el("code").textContent = code.slice(0, 3) + " " + code.slice(3);
  el("expiry").textContent =
    "Changes in " +
    Math.max(1, Math.ceil((expires - Date.now()) / 60000)) +
    " min";
  el("status").textContent = !devices.length
    ? "Open WatchLink on your phone to pair."
    : online
      ? "Ready to receive files"
      : "Paired. Tap Receive on your phone to collect files.";
  const key = JSON.stringify([devices, active]);
  if (lastDevices !== key) {
    lastDevices = key;
    el("phones").replaceChildren();
    for (const phone of devices)
      el("phones").add(
        new Option(phone.name, phone.id, false, active === phone.id),
      );
    if (!devices.length) el("phones").add(new Option("No phone paired", ""));
    for (const id of ["phones", "files", "text", "forget"])
      el(id).disabled = !devices.length;
  }
  const pending = data.pendingFiles || [];
  const signature = JSON.stringify([active, pending, recent]);
  if (lastRows === signature) return;
  lastRows = signature;
  el("pending").hidden = !pending.length;
  el("pendingTitle").textContent =
    "To " + el("phones").selectedOptions[0].text + " (" + pending.length + ")";
  const stalled = pending.filter((item) =>
    ["interrupted", "blocked"].includes(item.state),
  );
  el("retryInterrupted").hidden = !stalled.length;
  el("retryInterrupted").onclick = () => action("retryInterrupted", active);
  el("recoveryHint").textContent = stalled.length
    ? "Check storage and Wi-Fi, retry here, then tap Receive on your phone. Paused files stay paused."
    : "Tap Receive on your phone to collect queued files.";
  el("pendingRows").replaceChildren();
  el("rows").replaceChildren();
  if (!recent.length) {
    const empty = document.createElement("p");
    empty.textContent = "Files you send or receive will appear here.";
    el("rows").append(empty);
  }
  for (const item of [...pending, ...recent]) {
    const row = document.createElement("div");
    row.className = "row";
    const name = document.createElement("b"),
      status = document.createElement("span");
    name.textContent = item.name;
    status.textContent =
      (item.direction === "sent" ? "Outgoing" : "Incoming") +
      " / " +
      item.state;
    row.append(name, status);
    if (
      item.direction === "sent" &&
      ["queued", "paused"].includes(item.state)
    ) {
      const b = document.createElement("button"),
        paused = item.state === "paused";
      b.textContent = paused ? "Resume" : "Pause";
      b.onclick = () => action(paused ? "resume" : "pause", item.id);
      row.append(b);
    }
    el(pending.includes(item) ? "pendingRows" : "rows").append(row);
  }
}
async function refresh() {
  try {
    draw(await api.status());
  } catch {
    say("Could not reach WatchLink. Restart the desktop app.");
  }
}
el("phones").onchange = (e) => action("select", e.target.value);
for (const id of ["folder", "files", "forget", "mirror"])
  el(id).onclick = async () => {
    el(id).disabled = true;
    try {
      await action(id);
    } finally {
      el(id).disabled =
        (id === "forget" && !el("phones").value) ||
        (id === "files" && !el("phones").value);
    }
  };
el("help").onclick = () => el("guide").showModal();
el("text").onclick = () => {
  el("draft").returnValue = "";
  el("draft").showModal();
};
el("draft").onclose = async () => {
  const note = document.querySelector("textarea");
  if (el("draft").returnValue === "send" && (await action("note", note.value)))
    note.value = "";
};
refresh();
setInterval(refresh, 2000);
