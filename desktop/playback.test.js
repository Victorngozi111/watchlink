const test = require("node:test"),
  assert = require("node:assert/strict");
const { playback } = require("./tools");
test("USB movie mode and positive delay", () => {
  const args = playback({ movie: true, sound: true, delay: 1000 });
  for (const f of [
    "--select-usb",
    "--video-buffer=55",
    "--audio-buffer=205",
    "--video-bit-rate=6M",
  ])
    assert.ok(args.includes(f));
});
test("Wireless playback caps resolution and compensates video", () => {
  const args = playback({
    movie: true,
    sound: true,
    connection: "wifi",
    delay: -50,
    size: "1920",
  });
  for (const f of [
    "--select-tcpip",
    "--video-buffer=150",
    "--audio-buffer=100",
    "--max-size=1280",
    "--video-bit-rate=3M",
  ])
    assert.ok(args.includes(f));
});
test("Recording keeps the screen visible and never adds audio", () => {
  const args = playback(
    { sound: true, movie: true, dark: true, separate: true },
    true,
  );
  assert.ok(args.includes("--no-audio") && args.includes("--no-control"));
  assert.ok(
    !args.includes("--turn-screen-off") && !args.includes("--new-display"),
  );
});
