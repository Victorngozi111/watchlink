const fs = require('node:fs');
const path = require('node:path');
function sharing(folder, clipboard, selected, screen) {
  const file = path.join(folder, 'sharing.json');
  let prefs = new Map();
  try { prefs = new Map(JSON.parse(fs.readFileSync(file, 'utf8'))); } catch {}
  let last = '', activeId, lastSeen = 0;
  const reset = () => { last = ''; activeId = null; lastSeen = 0; };
  function current(id) {
    const saved = prefs.get(id);
    return { automatic: saved?.automatic === true, sync: saved?.sync === true,
      live: activeId === id && Date.now() - lastSeen < 4500 };
  }
  function set(id, key, enabled) {
    if (!id || selected() !== id || !['automatic','sync'].includes(key)) throw Error('Choose a phone first');
    const copy = new Map(prefs);
    if (enabled === null) copy.delete(id);
    else copy.set(id, {...copy.get(id), [key]:enabled === true});
    fs.writeFileSync(file,JSON.stringify([...copy]),{mode:0o600});
    prefs = copy;
    reset();
  }
  function exchange(id, data) {
    if (!id || selected() !== id) return {sync:false};
    const state = current(id);
    const reply = {screen:screen(), sync:state.sync};
    if (!state.sync || data.enabled !== true) {reset();return reply;}
    const pics=require("./pictures");
    const read=()=>{try{return pics.read(clipboard)}catch{return ""}};
    const val=read();
    const fingerprint=x=>typeof x==="string"?x:require("node:crypto").createHash("sha256").update(x.image).digest("hex");
    const text=fingerprint(val);
    if (!state.live) last = text;
    activeId = id;
    lastSeen = Date.now();
    if(data.image){
      pics.write(clipboard,{image:data.image});last=fingerprint(read());
    }else if (typeof data.text === 'string' && data.text && Buffer.byteLength(data.text)<=32768) {
      clipboard.writeText(data.text);
      last = data.text;
    } else if (text !== last) {
      last = text;
      if(val.image)reply.image=val.image;else if(text && Buffer.byteLength(text)<=32768)reply.text=text;
    }
    return reply;
  }
  const expiry=setInterval(()=>{if(Date.now()-lastSeen>4500)reset()},2000);
  expiry.unref();
  return {current,set,exchange,reset};
}
async function drop(link, prefs, value, approve) {
  const peer=link.selected();
  if(!peer || peer.id!==value?.phone || !Array.isArray(value.files) || !value.files.length)
    throw Error('Check the selected phone and drop the files again');
  for(const file of value.files){
    const stat=fs.lstatSync(file);
    if(!stat.isFile() || stat.size>2*1024**3)throw Error('Drop regular files up to 2 GB. Use Send folder for directories.');
  }
  if(!prefs.current(peer.id).automatic && !await approve(peer,value.files.length))return '';
  if(link.selected()?.id!==peer.id)throw Error('Phone changed. Drop the files again.');
  link.select(peer.id);
  link.bridge.enqueue(value.files);
  return 'Queued for '+peer.name;
}
module.exports={sharing,drop};
