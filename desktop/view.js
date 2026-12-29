const el = (id) => document.getElementById(id);
let lastDevices, lastRows;
const api = window.watchlink;
const fields = [
  "movie",
  "sound",
  "full",
  "top",
  "control",
  "separate",
  "dark",
  "connection",
  "size",
  "delay",
];
function settings() {
  return Object.fromEntries(
    fields.map((id) => [
      id,
      el(id).type === "checkbox" ? el(id).checked : el(id).value,
    ]),
  );
}
function showTiming() {
  el("timing").textContent = el("delay").value + " ms";
  el("delay").disabled = !el("movie").checked || !el("sound").checked;
}
for (const id of fields) {
  const input = el(id);
  if (!input) continue;
  try {
    const saved = JSON.parse(localStorage.getItem("playback") || "{}");
    if (
      !["control", "separate", "dark"].includes(id) &&
      Object.hasOwn(saved, id)
    )
      input[input.type === "checkbox" ? "checked" : "value"] = saved[id];
  } catch {}
  input.oninput = () => {
    if (id === "separate" && input.checked) el("dark").checked = false;
    if (id === "dark" && input.checked) el("separate").checked = false;
    showTiming();
    try {
      localStorage.setItem("playback", JSON.stringify(settings()));
    } catch {}
  };
}
showTiming();
window.addEventListener("dragover", (e) => {
  e.preventDefault();
  el("files").classList.add("dragging");
});
window.addEventListener("dragleave", () =>
  el("files").classList.remove("dragging"),
);
window.addEventListener("drop", (e) => {
  e.preventDefault();
  el("files").classList.remove("dragging");
  if (!api.filePath || !el("phones").value)
    return say("Select your phone first");
  const files = Array.from(e.dataTransfer.files, (f) => api.filePath(f)).filter(
    Boolean,
  );
  if (files.length) action("drop", { files, phone: el("phones").value });
});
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
  const canvas = el("qr");
  if (data.qr && canvas.dataset.code !== code) {
    const n = data.qr.length,
      step = 5;
    canvas.width = canvas.height = (n + 8) * step;
    const ctx = canvas.getContext("2d");
    ctx.fillStyle = "#fff";
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.fillStyle = "#091420";
    data.qr.forEach((row, y) =>
      [...row].forEach((bit, x) => {
        if (bit === "1")
          ctx.fillRect((x + 4) * step, (y + 4) * step, step, step);
      }),
    );
    canvas.hidden = false;
    canvas.dataset.code = code;
  }
  el("copyclip").disabled = !data.hasClip;
  el("copyclip").textContent = data.hasClip
    ? "Copy from phone"
    : "No text waiting";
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
    for (const id of [
      "phones",
      "files",
      "text",
      "forget",
      "archive",
      "pushclip",
    ])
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
      await action(id, id === "mirror" ? settings() : undefined);
    } finally {
      el(id).disabled =
        (id === "forget" && !el("phones").value) ||
        (id === "files" && !el("phones").value);
    }
  };
for (const id of ["archive", "pushclip", "copyclip", "record"])
  el(id).onclick = async () => {
    const selected = el("phones").value;
    if (
      id === "pushclip" &&
      !confirm(
        "Send your current clipboard text to " +
          el("phones").selectedOptions[0].text +
          "?",
      )
    )
      return;
    el(id).disabled = true;
    if (id === "record") el(id).textContent = "Close video to stop";
    try {
      await action(id, id === "record" ? settings() : selected);
    } finally {
      if (id === "record") el(id).textContent = "Record phone";
      el(id).disabled = id !== "record" && !el("phones").value;
      await refresh();
    }
  };
el("help").onclick = () => el("guide").showModal();
el("mini").onclick = async () => {
  if (await action("mini"))
    el("mini").textContent = document.body.classList.toggle("mini")
      ? "Expand"
      : "Mini window";
};
window.addEventListener("keydown", (e) => {
  if (!e.ctrlKey || !e.shiftKey || document.querySelector("dialog[open]"))
    return;
  const id = { M: "mirror", F: "files", T: "text", W: "mini" }[
    e.key.toUpperCase()
  ];
  if (id) {
    e.preventDefault();
    el(id).click();
  }
});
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
