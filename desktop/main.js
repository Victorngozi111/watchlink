const { app, BrowserWindow, ipcMain, dialog, shell } = require("electron");
const { clipboard } = require("electron");
const tools = require("./tools");
const path = require("node:path");
const { startLink } = require("./network");
if (!app.requestSingleInstanceLock()) {
  app.quit();
  return;
}
let link;
app.on("before-quit", () => link?.close());
app.on("window-all-closed", () => app.quit());
app
  .whenReady()
  .then(async () => {
    const win = new BrowserWindow({
      icon: path.join(__dirname,"watchlink.ico"), width: 1300,
      height: 880,
      minWidth: 720,
      minHeight: 610,
      backgroundColor: "#091420",
      autoHideMenuBar: true,
      webPreferences: {
        preload: path.join(__dirname, "preload.js"),
        sandbox: true,
        contextIsolation: true,
        nodeIntegration: false,
      },
    });
    win.webContents.setWindowOpenHandler(() => ({ action: "deny" }));
    win.webContents.on("will-navigate", (e) => e.preventDefault());
    link = await startLink(app.getPath("userData"), async (name, ip) => {
      const result = await dialog.showMessageBox(win, {
        type: "question",
        title: "Pair a phone",
        message: "Pair " + name + "?",
        detail:
          "Only approve if you entered the code on this phone. Address: " + ip,
        buttons: ["Pair", "Cancel"],
        cancelId: 1,
        defaultId: 1,
      });
      return result.response === 0;
    });
    const { bridge, discovery } = link;
    const laptopSharing = require("./laptop-session").laptopSession(win, () => link.selected());
    bridge.clips.laptopSession = laptopSharing.request;
    const {sharing,drop}=require('./sharing');
    const prefs=sharing(app.getPath('userData'),clipboard,()=>link.selected()?.id,tools.screen);
    bridge.clips.exchange=prefs.exchange;
    let asking=false;
    bridge.clips.request=async(peer,mode,connected)=>{
      const answer=message=>({message,screen:tools.screen()});
      if(asking||tools.screen()!=="idle")return answer("Close the existing session first");
      asking=true;
      const until=Date.now()+65000;
      const valid=()=>connected()&&Date.now()<until&&!win.isDestroyed();
      try{
        const record=mode==="record";
        if(win.isMinimized())win.restore();
        win.show();win.focus();
        const ok=await dialog.showMessageBox(win,{
          title:"WatchLink screen request",message:peer.name+" requested "+(record?"screen recording":"screen mirroring"),
          detail:"Continue only if you requested this. Connect just the phone you intend to share using USB or wireless debugging. Private app screens can appear black.",
          buttons:["Decline","Continue"],defaultId:0,cancelId:0
        });
        if(ok.response!==1||!valid())return answer("Request declined or expired");
        let started;
        const shown=new Promise(r=>started=()=>r(answer("Open the app you want to share")));
        const done=tools.mirror(win,dialog,record,{connection:"auto",sound:true},started,valid)
          .then(message=>answer(message||"Cancelled on laptop"),err=>answer(err.message));
        return await Promise.race([shown,done]);
      }finally{asking=false}
    };
    ipcMain.handle("status", () => ({
      ...bridge.status(),
      sharing:prefs.current(link.selected()?.id), screen:tools.screen(),
      qr: tools.qr(link.pin, discovery.pairingCode().code),
      hasClip: !!bridge.clips.read(link.selected()?.id, "laptop"),
      displayId: link.displayId,
      ...discovery.pairingCode(),
      laptop: discovery.identity.name,
      active: link.selected()?.id,
      pendingFiles: bridge.pendingFor(link.selected()?.id),
      devices: bridge.profiles.list().map(({ name, id }) => ({ name, id })),
      recent: bridge.ledger
        .history()
        .filter((row) => !bridge.queue.has(row.id))
        .slice(0, 8)
        .map(({ id, name, state, direction }) => ({
          id,
          name,
          state,
          direction,
        })),
    }));
    let normal;
    ipcMain.handle("action", async (_, action, value) => {
      if (action === "mini") {
        if (!normal) {
          if (win.isMaximized()) win.unmaximize();
          normal = win.getBounds();
          win.setMinimumSize(360, 260);
          win.setSize(420, 350);
          win.setAlwaysOnTop(true);
        } else {
          win.setAlwaysOnTop(false);
          win.setMinimumSize(720, 610);
          win.setBounds(normal);
          normal = null;
        }
        return "";
      }
      if (action === "folder") return shell.openPath(bridge.received);
      if (action === "mirror" || action === "record")
        return tools.mirror(win, dialog, action === "record", value);
      if (action === "select") {
        laptopSharing.stop();
        prefs.reset();link.select(value);
        return "Phone selected";
      }
      const peer = link.selected();
      if (!peer) throw Error("Connect a phone first");
      link.select(peer.id);
      if (action === "sharing") {
        prefs.set(value.phone,value.key,!!value.enabled);
        return "Updated for "+peer.name;
      }
      if (action === "drop") return drop(link,prefs,value,async (target,count)=>{
        const result=await dialog.showMessageBox(win,{
          message:"Send "+count+(count===1?" file":" files")+" to "+target.name+"?",
          buttons:["Cancel","Send"],defaultId:0,cancelId:0});
        return result.response===1;
      });
      if (action === "retryInterrupted") {
        if (value !== peer.id)
          throw Error("The selected phone changed. Check it and try again.");
        const { retried, skipped } = bridge.retryInterrupted(value);
        return (
          retried +
          " requeued for " +
          peer.name +
          "." +
          (skipped
            ? " " + skipped + " changed or missing. Select those files again."
            : "") +
          (retried ? " Tap Receive on your phone." : "")
        );
      }
      if (
        ["archive", "pushclip", "copyclip"].includes(action) &&
        value !== peer.id
      )
        throw Error("Check the selected phone first");
      if (action === "archive") return tools.folder(win, dialog, link, peer);
      if (action === "pushclip") {
        bridge.clips.send(peer.id, "phone", require("./pictures").read(clipboard));
        return "Tap Copy from laptop on " + peer.name + " within five minutes";
      }
      if (action === "copyclip") {
        const text = bridge.clips.read(peer.id, "laptop");
        if (!text) throw Error("Send clipboard from your phone first");
        require("./pictures").write(clipboard,text);
        return "Copied from " + peer.name;
      }
      if (action === "forget") {
        const answer = await dialog.showMessageBox(win, {
          message: "Disconnect " + peer.name + "?",
          detail: "This phone will need a new pairing code.",
          buttons: ["Disconnect", "Cancel"],
          cancelId: 1,
          defaultId: 1,
        });
        if (answer.response === 0) {
          prefs.set(peer.id,"sync",null);
          bridge.clips.forget(peer.id);
          bridge.profiles.forget(peer.id);
          return "Phone disconnected";
        }
      }
      if (action === "files") {
        const picked = await dialog.showOpenDialog(win, {
          properties: ["openFile", "multiSelections"],
        });
        if (!picked.canceled) {
          link.select(peer.id);
          bridge.enqueue(picked.filePaths);
          return "Queued for " + peer.name;
        }
      }
      if (action === "note") {
        bridge.enqueueText(value);
        return "Text queued for " + peer.name;
      }
      if (action === "pause" || action === "resume") {
        if (bridge.queue.get(value)?.target !== peer.id)
          throw Error("Choose the original phone first.");
        bridge.pause(value, action === "pause");
        return "Queue updated";
      }
    });
    await win.loadFile("index.html");
  })
  .catch((error) => {
    dialog.showErrorBox("WatchLink", error.message);
    app.quit();
  });
