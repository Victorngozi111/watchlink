const $=id=>document.getElementById(id), api=window.watchlink;
const names=['Home','Files','Clipboard','Screen','Devices','Settings','Help'];
const iconsNav=['House','Folder','Clipboard','Monitor','Smartphone','Settings','CircleHelp'];
const esc=s=>String(s??'').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
const button=(text,cmd,k='',cls='ghost')=>'<button class="'+cls+'" data-cmd="'+esc(cmd)+'">'+(k?I(k):'')+text+'</button>';
const badge=k=>'<div class="badge">'+I(k)+'</div>';
const line=(k,t,d,b='')=>'<div class="line">'+(k?badge(k):'')+'<div class="grow"><b>'+esc(t)+'</b><small>'+esc(d)+'</small></div>'+b+'</div>';
const box=s=>'<div class="panel">'+s+'</div>', section=(s,b='')=>'<section><div class="spread"><h2>'+s+'</h2>'+b+'</div></section>';
const strip=(k,s,b='')=>'<div class="strip">'+I(k)+'<span>'+esc(s)+'</span>'+b+'</div>';
const tile=(k,t,d,n)=>button(badge(k)+'<b>'+t+'</b><small>'+esc(d)+'</small>',n,'','tile');
const flag=(t,on)=>'<div class="status '+(on?'':'offtext')+'"><i class="dot '+(on?'':'off')+'"></i>'+t+'</div>';
let tab=0,mini=false,data,last='',timer,depth=0,dropPhone,busy=false;
let play={movie:false,sound:true,full:false,top:false,delay:0,connection:'auto',size:'original'};
try{Object.assign(play,JSON.parse(localStorage.getItem('playback')||'{}'))}catch{}
Object.assign(play,{control:false,dark:false,separate:false});
const opt=(key,title,detail,on=play[key])=>line('',title,detail,'<button aria-label="'+title+'" class="switch '+(on?'active':'')+'" role="switch" aria-checked="'+!!on+'" data-cmd="opt:'+key+'"><i></i></button>');
const select=(id,list,value)=>'<select aria-label="'+id+'" id="'+id+'">'+list.map(([v,t])=>'<option value="'+esc(v)+'" '+(value===v?'selected':'')+'>'+esc(t)+'</option>').join('')+'</select>';
function toast(s){if(!s)return;$('notice').textContent=s;$('notice').classList.remove('hide');clearTimeout(timer);timer=setTimeout(()=>$('notice').classList.add('hide'),4200)}
function current(){return data.devices.find(d=>d.id===data.active)}
function queue(short=false){
 const rows=[...(data.pendingFiles||[]),...data.recent];
 return '<div class="panel list">'+(rows.length?rows.slice(0,short?3:rows.length).map(r=>{
 const pending=data.pendingFiles.some(p=>p.id===r.id);
 const action=pending&&['queued','paused'].includes(r.state)?button(r.state==='paused'?'Resume':'Pause',(r.state==='paused'?'resume:':'pause:')+r.id,'','link'):'';
 return line(pending?'Upload':'FileText',r.name,pending||r.direction==='sent'?'To phone':'From phone',flag(esc(r.state),!pending)+action);
 }).join(''):line('Folder','No transfers yet','Drop a file anywhere to get started.'))+'</div>';
}
function draw(){
 const d=data,p=current(),m=d.sharing||{},name=p?esc(p.name):'Add your phone';
 const status=d.online?'Connected':p?'Paired':'No paired device';
 const nav=i=>button('<span>'+names[i]+'</span>','go:'+i,iconsNav[i],tab===i?'on':'');
 $('nav').innerHTML='<div class="brand">'+I('Link2')+'<span>WatchLink</span></div>'+[0,1,2,3,4].map(nav).join('')+'<footer>'+nav(5)+nav(6)+'</footer>';
 const head='<header><h1>'+names[tab]+'</h1><div class="row">'+(d.devices.length>1?select('phones',d.devices.map(q=>[q.id,q.name]),d.active):'')+button(mini?'Expand':'Mini window','mini','PictureInPicture2')+(mini?'':button('Pair phone','pair','Plus','btn'))+'</div></header>';
 const drop='<div class="drop">'+I('Upload')+'<h2>'+(p?'Drop files for '+name:'Connect your phone')+'</h2><p>'+(m.automatic?'Send immediately':'Ask before sending')+'</p><div class="bar">'+(p?button('Send files','files','','btn')+button('Send folder','archive')+button('Send text','text'):button('Pair phone','pair','','btn'))+'</div></div>';
 const hero='<div class="hero"><div>'+flag(status,d.online)+'<h2>'+name+'</h2><p>'+(d.online?'Local network':p?'Open WatchLink on your phone to receive files.':'Use the same Wi-Fi or hotspot.')+'</p><div class="bar">'+(!p?button('Pair phone','pair','Plus','btn'):tab===4?button('Disconnect','forget','','danger'):button('Mirror screen','mirror','Monitor','btn')+button('Send files','files','Send'))+'</div></div>'+art+'</div>';
 const auto=opt('automatic','Send drops automatically','Release files anywhere in WatchLink to send to the selected phone.',m.automatic);
 const sync=opt('sync','Automatic clipboard','Both devices must enable sync. Otherwise send each item manually.',m.sync);
 const active=d.screen==='record'?'Recording window open':d.screen==='mirror'?'Mirror window open':'Ready';
 let body='';
 if(mini)body=drop;
 else switch(tab){
 case 0:body=hero+section('Quick actions')+'<div class="tiles">'+tile('Send','Files',m.automatic?'Drop to send':'Review before sending','go:1')+tile('Clipboard','Clipboard',m.sync?(m.live?'Sync active':'Waiting for phone'):'Ask first','go:2')+tile('Video','Record screen',d.screen==='record'?'Recording window open':'Save to laptop','go:3')+tile('Smartphone','My devices',d.devices.length+' paired','go:4')+'</div>'+section('Recent transfers',button('View all','go:1','ChevronRight','link'))+queue(true);break;
 case 1:body=drop+(p?auto:'')+section('Transfers',button('Received files','folder','FolderOpen','link'))+queue();
 if(d.pendingFiles.some(r=>['blocked','interrupted'].includes(r.state)))body+=strip('RefreshCw','Some files need another try.',button('Retry','retryInterrupted','','link'));break;
 case 2:body='<h2>Share text and images</h2><p>Choose how this laptop and '+name+' exchange text.</p><div class="two">'+[true,false].map(on=>button('<span>'+(on?'Automatic':'Ask first')+'<small>'+(on?'Sync new text and images while WatchLink is open on your phone.':'Review text before sharing it.')+'</small></span>','sync:'+on,on?'RefreshCw':'ShieldCheck','mode '+(on===!!m.sync?'active':''))).join('')+'</div>'+strip('Info',!p?'Pair a phone first.':m.live?'Sync active. New copied text can include passwords and private messages.':m.sync?'Enable Automatic on your phone and keep WatchLink in focus.':'Only items you choose to send will be shared.')+section('Send once')+box(line('Copy','Laptop clipboard','Available for five minutes',button('Send to phone','pushclip'))+line('Clipboard','Phone clipboard',d.hasClip?'Ready to copy':'Nothing waiting',d.hasClip?button('Copy','copyclip'):'')+line('FileText','Write a message','Send as a text file',button('Type text','text')));break;
 case 3:body='<div class="two">'+box('<div class="screen">'+art+'<span class="tag">'+active+'</span></div><div class="bar">'+(d.screen==='idle'?button('Mirror screen','mirror','Monitor','btn')+button('Record screen','record','Video'):strip('Info','Passwords and private pages stay black. Close the video window to stop'+(d.screen==='record'?' and save.':'.')) )+'</div>'+line('Cable','Connection','',select('connection',[['auto','Automatic'],['usb','USB'],['wifi','Wireless ADB']],play.connection))+line('Maximize','Resolution','',select('size',['original','720','1080','1440','1920'].map(x=>[x,x==='original'?'Original':x]),play.size)))+box('<h2>Playback</h2>'+opt('movie','Smooth playback','Buffer video for more consistent timing')+opt('sound','Phone audio','Play sound on this laptop')+(play.movie&&play.sound?line('','Audio timing','','<label><span id="ms">'+esc(play.delay)+' ms</span> <input type="range" id="delay" min="-150" max="150" step="10" value="'+esc(play.delay)+'"></label>'):'')+opt('full','Full screen','Fill the display')+opt('top','Always on top','Keep the mirror visible')+opt('separate','Separate display','Use a virtual phone display')+opt('dark','Phone screen off','Does not lock the phone')+opt('control','Control phone','Use your mouse and keyboard'))+'</div>'+strip('Info','Connect one approved Android device over USB or wireless debugging. Changes apply next time. Recordings are silent.');break;
 case 4:body=hero+section('Paired phones')+box(d.devices.map(q=>line('Smartphone',q.name,q.id===d.active?'Selected':'Paired',q.id===d.active?'':button('Select','select:'+q.id))).join('')||line('QrCode','Pair your first phone','Scan the laptop code',button('Pair','pair')));break;
 case 5:body=section('Sharing with '+name)+box(p?auto+sync:line('Smartphone','Choose a phone first','',button('Pair phone','pair')))+section('Display')+box(line('Monitor','Mirror and recording','Audio and video settings',button('Edit','go:3'))+line('PictureInPicture2','Mini window','Keep a small drop target on top.',button('Open','mini')))+section('Shortcuts')+box(['Mirror','Send files','Send text','Mini window'].map((t,i)=>line('',t,'','<kbd>Ctrl + Shift + '+['M','F','T','W'][i]+'</kbd>')).join(''));break;
 case 6:body=box(line('Smartphone','Connect your phone','Join the same Wi-Fi and scan the pairing code.',button('Pair','pair'))+line('Upload','Drop to send','Hover over WatchLink on the Windows taskbar. Release inside the window.',button('Settings','go:5'))+line('Clipboard','Clipboard paused?','Unlock WatchLink and enable Automatic on both devices. Android needs WatchLink in focus.',button('Clipboard','go:2'))+line('Monitor','Mirror your phone','Approve USB or wireless debugging. Pairing alone only enables transfers.',button('Screen','go:3')));break;
 }
 $('root').innerHTML=head+body;
}
function pairing(){
 if(!$('qr')||!data.qr)return;
 const c=$('qr'),n=data.qr.length;
 c.width=c.height=(n+8)*5;
 const ctx=c.getContext('2d');ctx.fillStyle='#fff';ctx.fillRect(0,0,c.width,c.height);ctx.fillStyle='#091420';
 data.qr.forEach((r,y)=>[...r].forEach((v,x)=>{if(v==='1')ctx.fillRect((x+4)*5,(y+4)*5,5,5)}));
 $('code').textContent=data.code.slice(0,3)+' '+data.code.slice(3);
}
async function refresh(){
 try{const next=await api.status();const sig=JSON.stringify({...next,qr:null});data=next;
 if(sig!==last&&!document.querySelector('input[type=range]:focus')){last=sig;draw()}
 if($('modal').open&&$('qr'))pairing();
 }catch(e){toast('Unable to refresh WatchLink. '+e.message)}
}
async function run(cmd,value){
 try{const result=await api.action(cmd,value);toast(result);if(cmd==='mini'){mini=!mini;document.body.classList.toggle('mini',mini);draw()}await refresh()}
 catch(e){toast(e.message.split('Error: ').pop())}
}
function save(){localStorage.setItem('playback',JSON.stringify(play))}
function execute(key){
 const [cmd,v]=key.split(/:(.*)/s),id=data.active;
 switch(cmd){
 case 'go':tab=Number(v);draw();scrollTo(0,0);return;
 case 'pair':$('modal').innerHTML='<h2>Connect to '+esc(data.laptop)+'</h2><p>Scan in WatchLink or enter the code.</p><canvas id="qr"></canvas><div class="code" id="code"></div><p>Laptop ID '+esc(data.displayId)+'</p><div class="bar">'+button('Done','close','','btn')+'</div>';pairing();$('modal').showModal();return;
 case 'text':$('modal').innerHTML='<h2>Send to '+esc(current()?.name||'phone')+'</h2><input id="draft" placeholder="Type your message"><div class="bar">'+button('Cancel','close')+button('Send','submit','','btn')+'</div>';$('modal').dataset.peer=id;$('modal').showModal();return;
 case 'submit':if(!$('draft').value.trim())return;$('modal').close();if(id!==$('modal').dataset.peer)return toast('Choose the phone again');return run('note',$('draft').value);
 case 'close':$('modal').close();return;
 case 'opt':
 if(v==='automatic')return run('sharing',{key:v,phone:id,enabled:!data.sharing.automatic});
 if(v==='sync')return execute('sync:'+!data.sharing.sync);
 play[v]=!play[v];if(v==='dark'&&play.dark)play.separate=false;if(v==='separate'&&play.separate)play.dark=false;save();draw();return;
 case 'sync':if(v==='true'&&!data.sharing.sync&&!confirm('Automatically share new clipboard text and images with '+(current()?.name||'this phone')+' while WatchLink is open on the phone? Copied passwords may be included.'))return;
 return run('sharing',{key:'sync',phone:id,enabled:v==='true'});
 case 'pushclip':if(!confirm('Share your current clipboard with '+current()?.name+'?'))return;break;
 case 'mirror':case 'record':if(busy)return toast('Close the video window first');busy=true;toast(cmd==="record"?"Choose a location for the silent MP4":"Finding the approved phone…");return run(cmd,{...play}).finally(()=>busy=false);
 }
 return run(cmd,v||id)
}
document.addEventListener('click',e=>{const b=e.target.closest('[data-cmd]');if(b)execute(b.dataset.cmd)});
document.addEventListener('input',e=>{const t=e.target;if(t.id==='phones')run('select',t.value);if(['size','delay','connection'].includes(t.id)){play[t.id]=t.value;save();if(t.id==='delay')$('ms').textContent=t.value+' ms'}});
function clearDrag(){depth=0;$('dropTarget').hidden=true}
window.addEventListener('dragenter',e=>{
 e.preventDefault();if(depth++===0){dropPhone=data?.active;$('dropTarget').textContent=current()?(data.sharing.automatic?'Release to send to ':'Review before sending to ')+current().name:'Choose a phone first';$('dropTarget').hidden=false}
});
window.addEventListener('dragover',e=>{e.preventDefault();e.dataTransfer.dropEffect='copy'});
window.addEventListener('dragleave',()=>{if(--depth<=0)clearDrag()});
window.addEventListener('dragend',clearDrag);
window.addEventListener('drop',e=>{
 e.preventDefault();clearDrag();
 if(!dropPhone||dropPhone!==data.active)return toast('Select your phone first');
 const files=Array.from(e.dataTransfer.files,f=>api.filePath(f)).filter(Boolean);
 if(files.length)run('drop',{files,phone:dropPhone});else toast('Drop a file from your computer');
 dropPhone=null;
});
window.addEventListener('keydown',e=>{if(!e.ctrlKey||!e.shiftKey||$('modal').open)return;
 const cmd={M:'mirror',F:'files',T:'text',W:'mini'}[e.key.toUpperCase()];if(cmd){e.preventDefault();execute(cmd)}});
refresh();setInterval(refresh,2000);
