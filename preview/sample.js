// No Electron, network, local storage or file APIs. Reload to reset.
(() => {
  const devices = [
    { name: "Demo phone", id: "phone" },
    { name: "Demo tablet", id: "tablet" },
  ];
  const entry = (id, name, state) => ({ id, name, state, direction: "sent" });
  const queues = {
    phone: [
      entry(1, "Lecture recording.mp4", "interrupted"),
      entry(2, "Course notes.pdf", "paused"),
      entry(3, "Design sketch.png", "queued"),
    ],
    tablet: [entry(4, "Project brief.pdf", "queued")],
  };
  const recent = [entry(5, "Reading list.txt", "complete")];
  let active = "phone",
    counter = 5;
  const expires = Date.now() + 600000;
  document.getElementById("restart").onclick = () => location.reload();
  document.getElementById("receive").onclick = () => {
    for (const item of queues[active])
      if (item.state === "queued")
        recent.unshift({ ...item, state: "complete" });
    queues[active] = queues[active].filter((item) => item.state !== "queued");
    refresh();
    say("Simulation complete. No files were moved.");
  };
  window.watchlink = {
    status: async () => ({
      devices,
      active,
      online: true,
      laptop: "Demo laptop",
      code: "000000",
      displayId: "SAMPLE",
      expires,
      recent: recent.slice(0, 8),
      pendingFiles: queues[active],
    }),
    action: async (name, value) => {
      const items = queues[active];
      if (name === "select") active = value;
      else if (name === "retryInterrupted") {
        for (const item of items)
          if (item.state === "interrupted") item.state = "queued";
        return "Ready. Choose Simulate Receive above.";
      } else if (name === "resume" || name === "pause") {
        const item = items.find((item) => item.id === value);
        if (item) item.state = name === "resume" ? "queued" : "paused";
      } else if (name === "files" || name === "note") {
        items.push(
          entry(
            ++counter,
            name === "files" ? "Sample photo.jpg" : "Sample note.txt",
            "queued",
          ),
        );
        return "Sample added. No actual files or text are saved.";
      } else return "This action needs the installed app and a real device.";
      return "Preview updated.";
    },
  };
})();
