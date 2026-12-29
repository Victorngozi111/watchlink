'use strict';
const root=document.getElementById('app'), $=id=>document.getElementById(id);
const safe=v=>String(v??'').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
const ask=(op,...args)=>Phone.post(JSON.stringify([op,...args]));
const val=id=>$(id)?.value||'';
const input=(id,label,value='',kind='text')=>'<input autocomplete="off" autocapitalize="off" spellcheck="false" id="'+id+'" type="'+kind+'" placeholder="'+label+'" aria-label="'+label+'" value="'+safe(value)+'">';
const pass=(id,label)=>input(id,label,'','password');
const step=(label,key,v)=>'<div class="step"><b>'+label+'</b><button onclick="change('+key+',-1)">−</button><strong>'+v+'</strong><button onclick="change('+key+',1)">+</button></div>';
let live=false,screenState='unknown',state={}, laptop='', device='', faceTitle='', timer, rules=[], rule=-1, phrase='', action='play', apps=[], startPage=0;
let isImage=false,clipboard='', draft='', file='', nearby=[], chosen=0, scanCode='', jobs=[], active=false;
const actions={play:'Play music',pause:'Pause music',next:'Next track',previous:'Previous track',volume_up:'Turn up volume',volume_down:'Turn down volume',send:'Send files',receive:'Receive files',history:'Transfer history',lock:'Lock WatchLink',app:'Open an app'};
function init(s,n){
  state=s; live=false;screenState="unknown"; laptop=safe(s.laptop||'My laptop'); device=s.name;faceTitle=s.faceTitle||'';
  style=s.style; type=s.type; count=s.count; seconds=Math.max(5,s.seconds);
  rules=s.rules||[];startPage=n;light=s.light;
  if(!s.unlocked){clipboard=draft=file=phrase=scanCode='';jobs=[];nearby=[];apps=[];active=false}
  show(n);
}
function choose(i){type=i;change(0,0)}
function change(k,d){
  if(k)seconds=Math.max(5,Math.min(60,seconds+d));
  else {count=Math.max(1,Math.min(10,count+d));seconds=Math.max(5,count*(type===5?3:2))}
  show(2);
}
function show(n,html){
  if(current===49&&n!==49)endLaptopSession();
  clearTimeout(timer);clearTimeout(delay);current=n;
  root.onpointerdown=root.onpointermove=root.onpointerup=root.onpointercancel=null;
  if(n!==33 && n!==34)clipboard="";
  ask("capturePage",n);
  root.className=n===6?'body pad':'body';
  root.innerHTML=html??layout(n);root.scrollTop=0;
  if(n===6)startClock();
  if(n===6||n===3)bindGesture(n===6?root:$('practice'));
  if(n===7&&state.biometric)ask('bioUnlock');
  if(n===12)ask('status');
  if(state.unlocked)ask('watchScreen',[14,23,37,21].includes(n));
  if(n===26)$('search').oninput=()=>listApps();
  if(n===7||n===44)$('pw').onkeydown=e=>{if(e.key==='Enter')openPage(103)};
}

function pickFace(i){
 device=val('device');faceTitle=val('faceTitle').trim();if(faceTitle===names[style])faceTitle='';style=i;show(0)
}
function lockFace(){
 const kind=state.style;
 const faces=[
 '<button class="power '+(light?'lit':'')+'" aria-label="Toggle flashlight" onclick="powerClick(event)">'+I('Power')+'</button><h2 id="light">'+(light?'Torch on':'Torch off')+'</h2>',
 hero('Link2'),
 '<div class="breathe"></div><h2 id="breath">Breathe in</h2>'+p('Follow the blue circle'),
 '<button class="lightPanel" onclick="togglePanel(this)">Tap to dim</button>',
 '<div id="clock"></div>'+p(new Date().toLocaleDateString(undefined,{weekday:'long',month:'long',day:'numeric'})),
 hero('CloudSun')+p('See the forecast in your browser.')+btn('Open weather search',147,'CloudSun')
 ];
 return '<div class="faceBody">'+'<button class="blue" aria-label="Open WatchLink" onclick="openPage(7)">'+h(safe(state.faceTitle||names[kind]))+'</button>'+faces[kind]+'</div>';
}
function togglePanel(b){
 const dim=b.textContent==='Tap to dim';
 b.style.background=dim?'#6c819b':'white';b.textContent=dim?'Tap to brighten':'Tap to dim'
}
function startClock(){
 const tick=()=>{
  if(current!==6)return;
  if($('clock'))$('clock').textContent=new Date().toLocaleTimeString([], {hour:'2-digit',minute:'2-digit'});
  if($('breath'))$('breath').textContent=$('breath').textContent==='Breathe in'?'Breathe out':'Breathe in';
  delay=setTimeout(tick,$('breath')?4000:1000)
 };
 if($('clock'))tick();else if($('breath'))delay=setTimeout(tick,4000);
}
let laptopSessionId='', laptopRequest=0, laptopTimer, laptopInputs=[];
function endLaptopSession(){
  clearTimeout(laptopTimer);
  laptopRequest++;
  laptopInputs=[];
  if(laptopSessionId)ask('laptopSession',{action:'stop',id:laptopSessionId},laptopRequest);
  laptopSessionId='';
}
function laptopPanel(){
  return page('Laptop screen',
    p('<span id="laptopShareStatus">Approve the request on your laptop</span>')+
    '<img id="laptopDisplay" alt="Live laptop display" hidden style="width:100%;max-height:65vh;object-fit:contain;touch-action:none;user-select:none">'+
    '<div id="laptopShareControls" hidden>'+p('Tap to click. Drag to move an item.')+
    '<div class="pair"><button onclick="laptopClickMode=\'right\'">Right click</button><button onclick="laptopClickMode=\'double\'">Double click</button>'+
    '<button onclick="scrollLaptop(false)">Scroll up</button><button onclick="scrollLaptop(true)">Scroll down</button></div>'+
    input('laptopText','Type on the laptop')+
    '<div class="pair"><button onclick="typeOnLaptop()">Send text</button>'+
    ['Enter','Backspace','Tab','Escape','Up','Down','Left','Right'].map(key=>'<button onclick="queueLaptopInput({kind:\'key\',key:\''+key+'\'})">'+key+'</button>').join('')+
    '</div></div>'+btn('End sharing',175),14);
}
let laptopClickMode='click', laptopPointer={x:.5,y:.5};
function queueLaptopInput(input){
  if(laptopSessionId&&laptopInputs.length<12)laptopInputs.push(input);
}
function scrollLaptop(down){queueLaptopInput({kind:'scroll',...laptopPointer,down})}
function typeOnLaptop(){
  const field=$('laptopText');
  if(field.value.length>400){$('laptopShareStatus').textContent='Enter up to 400 characters at a time';return}
  if(field.value){queueLaptopInput({kind:'text',text:field.value});field.value=''}
}
function bindLaptopDisplay(image){
  let start;
  const point=e=>{
    const bounds=image.getBoundingClientRect();
    const scale=Math.min(bounds.width/image.naturalWidth,bounds.height/image.naturalHeight);
    const width=image.naturalWidth*scale,height=image.naturalHeight*scale;
    if(!width||!height)return;
    const x=(e.clientX-bounds.left-(bounds.width-width)/2)/width;
    const y=(e.clientY-bounds.top-(bounds.height-height)/2)/height;
    if(x>=0&&x<=1&&y>=0&&y<=1)return {x,y};
  };
  image.ondragstart=e=>e.preventDefault();
  image.onpointerdown=e=>{
    start=point(e);
    if(start)image.setPointerCapture(e.pointerId);
  };
  image.onpointercancel=()=>{start=null};
  image.onpointerup=e=>{
    const end=point(e);
    if(start&&end){
      laptopPointer=end;
      const drag=laptopClickMode==='click'&&Math.hypot(end.x-start.x,end.y-start.y)>.015;
      queueLaptopInput(drag?{kind:'drag',...start,endX:end.x,endY:end.y}:{kind:laptopClickMode,...end});
      laptopClickMode='click';
    }
    start=null;
  };
}
function readLaptopSession(request,reply){
  if(current!==49||request!==laptopRequest)return;
  if(reply.error){
    endLaptopSession();
    $('laptopShareStatus').textContent=reply.error;
    $('laptopShareControls').hidden=$('laptopDisplay').hidden=true;
    $('laptopDisplay').removeAttribute('src');
    return;
  }
  if(reply.id)laptopSessionId=reply.id;
  if(reply.image){
    const image=$('laptopDisplay');
    image.onerror=()=>{
      if(current===49&&request===laptopRequest)readLaptopSession(request,{error:'Could not display the laptop image. Reconnect to try again.'});
    };
    image.src='data:image/jpeg;base64,'+reply.image;
    if(image.hidden){
      image.hidden=$('laptopShareControls').hidden=false;
      $('laptopShareStatus').textContent='Viewing and controlling the main display';
      bindLaptopDisplay(image);
    }
  }
  if(laptopSessionId)laptopTimer=setTimeout(()=>{
    ask('laptopSession',{action:'frame',id:laptopSessionId,input:laptopInputs.shift()},request);
  },95);
}
function screenPanel(record){
 return page(record?'Record screen':'Mirror screen',mid(hero(record?'Video':'Monitor')+'<h2 id="screenState">'+screenLabel()+'</h2>'+p('Approve the request on your laptop. Connect one phone by USB or wireless debugging.')+p('Open the app you want to share. Private screens may appear black.'))+(record?p('Choose where to save the silent MP4 on your laptop. Close the video window to finish.'):'')+btn(record?'Request recording':'Request mirror',record?145:144,record?'Video':'Monitor')+sub('Back home',12))
}
function voiceButton(){
 return state.voice&&state.voice!=='Off'?p(state.voice)+btn('Stop listening',136,'Mic'):btn('Hands-free listening',38,'Mic')
}
function layout(n){
 switch(n){
 case 0:return phoneTop(state.unlocked?27:-1)+h('Make it yours')+p('Choose a design and edit the title below.')+mid(hero(styles[style]))+'<div class="pair">'+styles.map((k,i)=>'<button aria-label="'+names[i]+'" class="mini" aria-pressed="'+(i===style)+'" onclick="pickFace('+i+')">'+I(k)+'</button>').join('')+'</div>'+'<label for="faceTitle">Screen title</label>'+input('faceTitle','Screen title',faceTitle||names[style])+input('device','Device name',device)+btn(state.unlocked?'Save':'Continue',100);
 case 1:return page('Set a password',hero('KeyRound')+pass('pw','Password')+pass('confirm','Confirm password')+p('Any character works. Longer passwords are harder to guess.')+end+btn('Continue',101),0);
 case 2:return page('Choose a gesture','<div class="tiles tight">'+types.map((t,i)=>'<button class="tile '+(i===type?'chosen':'')+'" onclick="choose('+i+')">'+I(symbols[i])+t+'</button>').join('')+'</div>'+step('Repeats',0,count)+step('Time limit',1,seconds+' s')+p('Take up to '+seconds+' seconds for all '+count+' repeats.')+end+btn('Practise',3),state.configured?27:12);
 case 3:return page('Try it now',p(type===5?'Draw circles in either direction. You can keep your finger down.':types[type]+' '+count+' times in the area below.')+'<div id="practice" class="pad center grow"><div class="circle">'+I(symbols[type])+'</div><h2 id="progress">0 of '+count+'</h2>'+p('Start when you’re ready')+'</div>'+sub('Change gesture',2),2);
 case 4:return page('That worked',mid(hero('Check')+'<h2>'+types[type]+' × '+count+'</h2>'+p('Up to '+seconds+' seconds'))+btn('Save and lock',102)+sub('Change gesture',2),3);
 case 5:return mid(hero('Flashlight')+h('Use the flashlight?')+p('Android needs camera access to turn on the flash. The torch doesn’t take photos or record video.'))+btn('Continue',104)+sub('Not now',6);
 case 6:return lockFace();
 case 7:case 44:return phoneTop(6)+mid(hero('LockKeyhole')+h(n===7?'Welcome back':'Try again')+p(n===7?'Enter your password':'That password didn’t match.')+pass('pw','Password'))+btn('Unlock',103)+(state.biometric?sub('Use fingerprint or face',139):'')+sub('Back',6);
 case 8:return wait('Unlocking','Checking your password on this phone');
 case 9:return page('Connect a laptop',mid(art+p('Open WatchLink on your laptop and join the same Wi-Fi or hotspot.'))+btn('Scan QR code',10,'ScanLine')+sub('Find nearby laptops',105)+sub('Skip for now',12),12);
 case 10:return page('Scan the code',mid(hero('QrCode')+p('Use the camera to scan the code on your laptop.'))+btn('Open camera',106)+sub('Enter code instead',105),9);
 case 11:return wait('Waiting for approval','Approve this phone on '+safe(nearby[chosen]?.name||'your laptop')+'.');
 case 12:return phoneTop(6,true)+h(laptop)+'<button id="status" style="text-align:left;font-weight:bold" class="blue" onclick="openPage(30)">'+(state.connected?'Connected':state.laptop?'Check connection':'Connect a laptop')+'</button>'+art+(state.autoClip?p('<span id="syncStatus">Clipboard '+(live?'active':'waiting')+'</span>'):'')+'<div class="tiles">'+tile('Send','Send files',15)+tile('Clipboard','Clipboard',21)+tile('Monitor','Mirror screen',14)+tile('Video','Record screen',23)+'</div>'+tabs(12);
 case 13:case 14:return screenPanel(false)+btn('View and control laptop',174,'Laptop');
 case 49:return laptopPanel();
 case 15:return phoneTop(12,true)+h('Files')+cell('Files','Send files',107,'Photos, videos and documents')+cell('Folder','Send a folder',108,'Pack as ZIP')+cell('Inbox','Receive files',109)+cell('History','Transfer history',110)+cell('Image','Photo backup',22)+tabs(15);
 case 16:return page('Send to '+laptop+'?',mid(hero('FileImage')+'<h2>'+safe(file)+'</h2>')+btn('Send file',111,'Send')+sub('Cancel',15),15);
 case 17:case 18:return page(n===17?'Sending':'Transfer paused',mid(hero(n===17?'Upload':'Pause')+'<h2 id="stage">Connecting</h2><div style="width:100%"><div class="progress"><i id="fill" style="width:0%"></i></div><p id="amount"></p></div>')+btn(n===17?'Pause':'Resume',112,n===17?'Pause':'Play')+sub('Cancel transfer',113)+sub('View history',110),15);
 case 20:return page('Transfer history',(active?cell('Upload','Active transfer',114):'')+(jobs.length?jobs.map((j,i)=>cell(j.complete?'Check':'RefreshCw',safe(j.name),1000+i,safe(j.state))).join(''):p('No transfers yet'))+end+sub('Refresh',110),15);
 case 21:return page('Clipboard',p('Share text and images with '+laptop)+ '<div class="tiles">'+tile('RotateCw','Automatic',140,state.autoClip?'chosen':'')+tile('Check','Ask first',141,state.autoClip?'':'chosen')+'</div><p id="syncStatus">'+syncLabel()+'</p>'+cell('Copy','Send clipboard',115,'Review before sending')+cell('Download','Copy from laptop',116)+cell('Text','Type a message',35));
 case 22:return page('Photo backup',mid(hero('Image')+p(state.backup?'New photos go to '+laptop+'.':'Send new photos from a folder you choose to '+laptop+'.'))+cell('Folder',state.backup?'Stop backup':'Choose folder',state.backup?117:118)+sub('Cancel',15),15);
 case 23:return screenPanel(true);
 case 24:return phoneTop(12,true)+h('Voice commands')+voiceButton()+p('Try “back”, “home”, “minimize”, “lock phone”, “next song” or “Hey Chat”. Say “stop listening” to finish.')+cell('LockKeyhole','Lock phone by voice',151,state.phoneLock?'Enabled':'Off')+cell('Plus','Add command',120)+cell('AppWindow','Open an app',121)+tabs(24)+rules.map((r,i)=>cell('Music',safe(r.phrase),2000+i,safe(actions[r.action]||r.action.slice(4)))).join('');
 case 25:return page(rule<0?'New command':'Edit command',p('When I say')+input('phrase','Your phrase',phrase)+p('Do this')+cell('Music',safe(actions[action]||action.slice(4)),40)+end+btn('Save command',122)+(rule>=0?sub('Delete command',123):'')+sub('Cancel',24),24);
 case 26:return page('Choose an app',input('search','Search apps')+'<div id="apps" class="body" style="height:auto">'+appList('')+'</div>',25);
 case 27:return phoneTop(12)+h('Settings')+cell('Fingerprint','Fingerprint or face unlock',142,state.biometric?'On · opens automatically':'Off · tap to set up')+cell('Laptop','My devices',30)+cell('Fingerprint','Opening gesture',2)+cell('Palette','Start screen and icon',0,safe(state.faceTitle||names[state.style]))+cell('KeyRound','Change password',28)+cell('Bell','Background transfers',41)+cell('Info','Help and privacy',29)+sub('Lock now',6)+tabs(27);
 case 28:return page('Change password',pass('old','Current password')+pass('pw','New password')+pass('confirm','Confirm new password')+p('Use a longer password for better protection.')+end+btn('Save password',124),27);
 case 29:return page('Help and privacy',p('WatchLink connects your phone and laptop on the same local network.')+cell('Camera','Camera and flash',10)+cell('Mic','Microphone',38)+cell('Folder','Files and photos',22)+cell('Bell','Notifications',41)+end+p('Forgot the gesture? Hold the WatchLink icon and choose Unlock.'),27);
 case 30:return page('My devices',(state.laptop?cell('Laptop',laptop,12,state.connected?'Connected':'Paired')+cell('RefreshCw','Reconnect',125):'')+cell('ScanLine','Pair another laptop',9)+cell('Laptop','Nearby and saved',105)+(state.laptop?sub('Forget this laptop',42):''),27);
 case 31:return page('Enter the code',p('Check the ID on '+safe(nearby[chosen].name)+'. It should start with '+safe(nearby[chosen].pin)+'.')+input('code','Six digits',scanCode,'tel')+end+btn('Connect',126),9);
 case 32:return page('Send this folder?',mid(hero('Folder')+h(safe(file))+p('All visible files and subfolders will be included in the ZIP.'))+btn('Send ZIP',127)+sub('Cancel',15),15);
 case 33:case 34:return page(n===33?'Send to '+laptop+'?':'From '+laptop,'<div class="paper" style="white-space:pre-wrap">'+safe(clipboard)+'</div>'+end+btn((n===33?'Send ':'Copy ')+(isImage?'image':'text'),n===33?128:129)+sub('Cancel',21),21);
 case 35:return page('Send text','<textarea id="message" placeholder="Write something for your laptop"></textarea>'+end+btn('Send',130),21);
 case 36:return page('Back up '+safe(file)+'?',p('New photos will go to '+laptop+' even when the app is closed. Background transfers will turn on.')+end+btn('Start backup',131)+sub('Cancel',15),22);
 case 37:return layout(23);
 case 38:return page('Hands-free commands',mid(hero('Mic')+p('The microphone stays on when you switch apps or lock the screen. Speech is processed on this phone. Anyone nearby can trigger a command.')+p('Use the WatchLink notification to stop. Opening apps from the background may need a tap.'))+btn('Start listening',132)+sub('Cancel',24),24);
 case 39:return mid(hero('Check')+h('Done'))+btn('Back home',12);
 case 40:return page('Choose an action',Object.values(actions).map((a,i)=>cell('Music',a,3000+i)).join(''),25);
 case 41:return page('Background transfers',mid(hero('Bell')+p(state.auto?'Turn off background transfers and photo backup?':'Receive files while the app is closed. A notification shows when WatchLink is running.'))+btn(state.auto?'Turn off':'Enable transfers',133)+sub('Cancel',27),27);
 case 42:return page('Forget '+laptop+'?',p('You’ll need to pair again to reconnect.')+end+btn('Forget laptop',134)+sub('Cancel',30),30);
 case 43:return page('Try again',mid(hero('Timer')+h('Take your time')+p('Try again or give yourself a little longer.'))+btn('Try again',3)+(seconds<60?sub('Add 5 seconds',135):'')+sub('Change gesture',2),2);
 case 45:return page('Laptop unavailable',mid(art+p('Check that both devices are on the same Wi-Fi and WatchLink is open.'))+btn('Try again',105)+sub('Choose a laptop',30),9);
 case 46:return page('Starting voice controls',wait('Preparing','Allow microphone and notification access.')+sub('Cancel',136),24);
 case 47:return page('Camera unavailable',mid(hero('CameraOff')+p('Allow camera access in Android settings to use the flash.'))+btn('Back',6),6);
 }
}
function appList(q){return apps.map((a,i)=>a.name.toLowerCase().includes(q.toLowerCase())?cell('AppWindow',safe(a.name),4000+i):'').join('')}
function listApps(){$('apps').innerHTML=appList(val('search'))}
function busy(label){show(-2,wait(label,''))}
function fail(msg,n){show(-3,mid(hero('Info')+p(safe(msg)))+btn('Go back',n))}
function syncLabel(){return state.autoClip?(live?'Sync active while WatchLink is in focus':'Waiting for Automatic on both devices. Keep WatchLink in focus.'):'Review each item before sharing.'}
function screenLabel(){return ({mirror:'Mirror window open',record:'Recording window open',idle:'No active session'})[screenState]||'Laptop status unavailable'}
function openPage(n){

 if(n>=4000){action='app:'+apps[n-4000].pkg;return show(25)}
 if(n>=3000){action=Object.keys(actions)[n-3000];return action==='app'?ask('apps'):show(25)}
 if(n>=2000){rule=n-2000;({phrase,action}=rules[rule]);return show(25)}
 if(n>=1000)return ask('job',n-1000);
 if(n>=500){chosen=n-500;scanCode='';return nearby[chosen].saved?ask('activate',chosen):show(31)}
 switch(n){
 case -1:return ask('exit');
 case 6:if(state.unlocked)return ask('lock');break;
 case 2:if(current===27){type=state.type;count=state.count;seconds=Math.max(5,state.seconds)}break;
 case 0:if(current===27){style=state.style;device=state.name;faceTitle=state.faceTitle||''}break;
 case 12:if(current===2&&!state.configured)return ask('lock');break;
 case 40:phrase=val('phrase');break;
 case 100:faceTitle=val('faceTitle').trim();if(faceTitle===names[style])faceTitle='';device=val('device').trim().slice(0,50)||'My phone';return state.unlocked?ask('style',style,device,faceTitle):show(1);
 case 101:case 124:{
  const pw=val('pw'),old=val('old');
  if(!pw||pw!==val('confirm'))return ask('hint','Enter the same password twice');
  busy('Saving password');return ask(n===101?'create':'change',pw,old,style,device,faceTitle)}
 case 102:return ask('gesture',type,count,seconds);
 case 103:{const pw=val('pw');if(!pw)return;show(8);return ask('verify',pw)}
 case 104:show(6);return ask('torch',true);
 case 105:busy('Finding laptops');return ask('discover');
 case 106:return ask('scan');
 case 107:return ask('files');
 case 108:return ask('folder');
 case 109:busy('Checking inbox');return ask('inbox');
 case 110:return ask('jobs');
 case 111:return ask('send');
 case 112:return ask('pause');
 case 113:return ask('cancel');
 case 114:return ask('active');
 case 115:return ask('clipboard');
 case 116:busy('Checking clipboard');return ask('read');
 case 117:return ask('stopBackup');
 case 118:return ask('photos');

 case 120:case 121:rule=-1;phrase='';action='play';return n===121?ask('apps'):show(25);
 case 122:return ask('rule',rule,val('phrase'),action);
 case 123:return ask('delete',rule);
 case 125:busy('Reconnecting');return ask('reconnect');
 case 126:{const code=val('code');if(!/^\d{6}$/.test(code))return ask('hint','Enter six digits');show(11);return ask('pair',chosen,code)}
 case 127:return ask('zip');
 case 128:return ask('push');
 case 129:return ask('copy');
 case 130:if(val('message').trim())ask('sendText',val('message'));return;
 case 131:return ask('backup');
 case 132:show(46);return ask('speak');
 case 133:return ask('auto',!state.auto);
 case 134:return ask('forget');
 case 135:seconds=Math.min(60,seconds+5);return show(3);
 case 136:ask('voiceOff');if(current===46)show(24);return;
 case 137:return ask('receive');
 case 139:return ask('bioUnlock');
 case 140:return show(140,page('Automatic clipboard',mid(hero('Clipboard')+p('Share newly copied text and images both ways while WatchLink is open and in focus. Copied passwords and private messages could be included. Enable Automatic on the laptop too.'))+btn('Enable sync',143)+sub('Cancel',21),21));
 case 141:return ask('syncSetting',false);
 case 142:return show(142,page('Fingerprint or face',mid(hero('Fingerprint')+p('Android checks your identity after the opening gesture. You can still use your password.'))+(state.biometric?btn('Turn off',148):btn('Enable strong biometrics',148)+sub('Allow standard face unlock too',149))+sub('Cancel',27),27));
 case 148:case 149:return ask('toggleBio',n===149);
 case 151:return show(151,page('Lock phone by voice',p('Say “lock phone” while hands-free listening is on. Android asks you to grant permission to lock this device.')+btn(state.phoneLock?'Manage in Android settings':'Enable in Android',152)+sub('Back to Commands',24),24));
 case 152:return ask('phoneLock');
 case 174:
  laptopClickMode='click';laptopPointer={x:.5,y:.5};show(49);
  return ask('laptopSession',{action:'start'},++laptopRequest);
 case 175:return show(14);
 case 147:return ask('weather');
 case 144:case 145:
   if(!state.laptop)return show(9);
   busy('Waiting for laptop approval');
   return ask('requestScreen',n===145?'record':'mirror');
 case 143:return ask('syncSetting',true);
 }
 show(n)
}
function report(op,v){
 switch(op){
 case 'screenReply':screenState=v[0];show(v[1]);if(v[2])ask('hint',v[2]);break;
 case 'laptopSession':return readLaptopSession(v[0],v[1]);
 case 'voiceBack':if(![0,1,2,3,4,6,7,8,11,12,44,-2].includes(current))show([25,26,38,40].includes(current)?24:12);break;
 case 'voice':state.voice=v;if([6,24,46].includes(current))show(current===46?24:current);break;
 case 'live':live=v[0];screenState=v[1];if($('syncStatus'))$('syncStatus').textContent=current===12?(live?'Clipboard active':'Clipboard waiting'):syncLabel();if($('screenState'))$('screenState').textContent=screenLabel();break;
 case 'init':return init(v[0],v[1]);
 case 'status':state.connected=v;if($('status'))$('status').textContent=v?'Connected':state.laptop?'Paired':'Connect a laptop';break;
 case 'light':light=v;if($('light')&&root.querySelector('.power')){$('light').textContent=v?'Torch on':'Torch off';root.querySelector('.power').classList.toggle('lit',v)}break;
 case 'page':return show(v);
 case 'fail':return fail(v[0],v[1]);
 case 'apps':apps=v;return show(26);
 case 'rules':rules=v;return show(24);
 case 'files':file=v[0];return show(v[1]);
 case 'clip':isImage=!!v[2];clipboard=v[0];return show(v[1]);
 case 'jobs':jobs=v[0];active=v[1];return show(20);
 case 'inbox':return show(19,page('Receive files',p('From '+laptop)+(v.length?v.map(x=>'<div class="paper">'+safe(x)+'</div>').join('')+end+btn('Receive all',137,'Download'):mid(p('No files waiting'))+btn('Refresh',109)),15));
 case 'nearby':nearby=v[0];chosen=v[1];scanCode=v[2];if(chosen>=0)return show(31);
 return show(30,page('Choose a laptop',nearby.map((a,i)=>cell('Laptop',safe(a.name),500+i,a.saved?'Saved':'Nearby')).join('')+end+sub('Search again',105)+btn('Scan QR code',10),9));
 case 'begin':active=true;return show(v?18:17);
 case 'transfer':if(![17,18].includes(current))break;
 $('stage').textContent=v[0];$('amount').textContent=v[1];$('fill').style.width=v[2]+'%';break;
 case 'finish':active=false;if(current===20)return ask('jobs');if(![17,18].includes(current))break;
 return show(39,mid(hero(v[0]?'Check':'Info')+h(v[0]?'Done':'Interrupted')+p(safe(v[1])))+btn('Back home',12)+sub('Transfer history',110));
 }
}
function back(){
 if(state.unlocked&&current===0){style=state.style;device=state.name;faceTitle=state.faceTitle||'';return show(27)}
 if(state.unlocked&&[24,27].includes(current))return show(12);
 if(current===151)return show(24);
 if([6,0,12].includes(current)&&!state.unlocked)return ask('exit');
 if(current===12)return ask('lock');
 if(current===11||current===8||current===-2)return ask('lock');
 if(current===46)return openPage(136);
 const b=root.querySelector('.top button')||root.querySelector('.sub')||root.querySelector('.btn');
 if(b)b.click();else ask('lock')
}
let suppress=0;
function powerClick(e){if(!e.detail||Date.now()>suppress)ask('torch',false)}
function bindGesture(area){
 const practice=current===3;
 const mode=practice?type:state.type, target=practice?count:state.count;
 const limit=1000*Math.max(5,practice?seconds:state.seconds);
 let hits=0,start=0,track=null,points=[];
 function cancel(){hits=0;start=0;points=[];track=null;clearTimeout(timer)}
 function hit(){
   if(!track)return;
   if(performance.now()-start>limit){cancel();if(practice)show(43);return}
   hits++; ask('pulse');
   if(practice)$('progress').textContent=hits+' of '+target;
   if(hits>=target){cancel();suppress=Date.now()+400;show(practice?4:7)}
 }
 area.onpointerdown=e=>{
   if(!e.isPrimary)return cancel();
   if(e.target.closest(".power"))suppress=0;
   const button=e.target.closest('button');
   if(button&&mode!==5&&mode!==2&&mode!==3&&mode!==4){cancel();return}
   if(!start){start=performance.now();timer=setTimeout(()=>{cancel();if(practice)show(43)},limit)}
   track={x:e.clientX,y:e.clientY,time:performance.now(),max:0,id:e.pointerId};
   points=[[track.x,track.y]];if(!button)area.setPointerCapture(e.pointerId);
 };
 area.onpointermove=e=>{
  if(!track||track.id!==e.pointerId)return;
  const x=e.clientX,y=e.clientY;
  track.max=Math.max(track.max,Math.hypot(x-track.x,y-track.y));
  if(track.max>15)suppress=Date.now()+500;
  if(mode!==5||Math.hypot(x-points.at(-1)[0],y-points.at(-1)[1])<3)return;
  points.push([x,y]);if(points.length>450)points.shift();
  if(points.length>=9&&circle(points)){points=[[x,y]];hit()}
 };
 area.onpointercancel=cancel;
 area.onpointerup=e=>{
   if(!track||e.pointerId!==track.id)return;
   const t=track,dx=e.clientX-t.x,dy=e.clientY-t.y,dt=performance.now()-t.time;
   const r=area.getBoundingClientRect(),tap=t.max<22&&dt<550;
   const corner=tap&&t.y-r.top<r.height*.35;
   if(t.max>15)suppress=Date.now()+400;
   if([tap,t.max<22&&dt>=450,dy< -45&&-dy>Math.abs(dx),dy>45&&dy>Math.abs(dx),dx< -45&&-dx>Math.abs(dy),false,corner&&t.x-r.left<r.width*.4,corner&&r.right-t.x<r.width*.4][mode])hit();
   track=null;
 };
}
function circle(points){
 const xs=points.map(a=>a[0]),ys=points.map(a=>a[1]);
 const l=Math.min(...xs),t=Math.min(...ys),w=Math.max(...xs)-l,h=Math.max(...ys)-t;
 if(Math.min(w,h)<42||Math.max(w,h)>2.2*Math.min(w,h))return false;
 if(Math.hypot(xs.at(-1)-xs[0],ys.at(-1)-ys[0])>.33*Math.max(w,h))return false;
 let angle=0,prev;
 for(const [x,y] of points){
  const dx=(x-l)/w-.5,dy=(y-t)/h-.5;
  if(Math.hypot(dx,dy)<.14)return false;
  const a=Math.atan2(dy,dx);
  if(prev!==undefined)angle+=Math.atan2(Math.sin(a-prev),Math.cos(a-prev));
  prev=a;
 }
 return Math.abs(angle)>5.5;
}
ask('ready');
