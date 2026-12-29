const { contextBridge, ipcRenderer, webUtils } = require("electron");
contextBridge.exposeInMainWorld("watchlink", {
  status: () => ipcRenderer.invoke("status"),
  filePath: (file) => webUtils.getPathForFile(file),
  action: (name, value) => ipcRenderer.invoke("action", name, value),
});
