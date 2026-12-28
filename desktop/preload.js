const { contextBridge, ipcRenderer } = require("electron");
contextBridge.exposeInMainWorld("watchlink", {
  status: () => ipcRenderer.invoke("status"),
  action: (name, value) => ipcRenderer.invoke("action", name, value),
});
