const { ipcRenderer } = require("electron");
window.addEventListener("DOMContentLoaded", () => {
  document.querySelector("#stop").addEventListener("click", () => ipcRenderer.send("watchlink:end-laptop-session"));
});
