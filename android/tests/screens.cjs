const fs=require('node:fs'),assert=require('node:assert/strict');
const {JSDOM}=require('jsdom');
const html=fs.readFileSync(__dirname+'/../assets/index.html','utf8').replace('<script src="app.js"></script>','<script>'+fs.readFileSync(__dirname+'/../assets/app.js','utf8')+'</script>');
const calls=[],errors=[];
const dom=new JSDOM(html,{runScripts:'dangerously',beforeParse(w){
 w.addEventListener('error',e=>errors.push(e.message));
 w.Phone={post:s=>calls.push(JSON.parse(s))};
}});
const w=dom.window,run=s=>w.eval(s);
assert.deepEqual(errors,[]);
assert.deepEqual(calls.shift(),['ready']);
run('init({unlocked:true,laptop:"Device <b>",style:0,name:"phone",type:5,count:3,seconds:9,configured:true},12);nearby=[{name:"Device",pin:"abc"}]');
for(let i=0;i<48;i++){
 if(i===19)run('report("inbox",["File"])');
 else run('show('+i+')');
 assert(!w.document.body.innerHTML.includes('<h1>undefined'));
 assert(!w.document.querySelector('#app').innerHTML.includes('undefined'),i+' missing icon or page');
}
run('report("clip",["<script>injection",33])');
assert.equal(w.document.querySelector('#app script'),null);
run('show(2);change(1,-99)');
assert.equal(run('seconds'),5);
run('choose(5);show(3)');
assert.equal(run('seconds'),9);
run('const z=$("practice");z.setPointerCapture=()=>{};z.onpointerdown({isPrimary:true,target:z,clientX:170,clientY:100,pointerId:1});for(let i=1;i<=180;i++){let a=i*Math.PI/30;z.onpointermove({clientX:100+70*Math.cos(a),clientY:100+70*Math.sin(a),pointerId:1})}');
assert.equal(run('current'),4);
run('show(7);$("pw").value="x";openPage(103)');
assert.equal(run('current'),8);assert.deepEqual(calls.pop(),['verify','x']);
assert.deepEqual(errors,[]);
for(let mode=0;mode<8;mode++){
 run(`{
 type=${mode};count=1;show(3);
 const a=$('practice');
 a.getBoundingClientRect=()=>({width:300,height:400,top:0,left:0,right:300});
 a.setPointerCapture=()=>{};
 const x=type===7?280:22,y=22;
 const event={target:a,isPrimary:true,pointerId:1,clientX:x,clientY:y};
 let time=100;performance.now=()=>time;
 a.onpointerdown(event);
 if(type===5)for(let i=1;i<=60;i++)a.onpointermove({...event,clientX:x+60*Math.cos(i*Math.PI/30)-60,clientY:y-60*Math.sin(i*Math.PI/30)});
 time+=type===1?600:130;
 a.onpointerup({...event,clientX:x-(type===4?80:0),clientY:y+(type===2?-70:type===3?70:0)});
 }`);
 assert.equal(run('current'),4,'mode '+mode);
}
run('show(6);show(7)');
assert.equal(run('root.onpointerdown'),null);
console.log('All eight opening gestures and listener cleanup passed');
for(let i=0;i<6;i++){
 run('show(0)');w.document.querySelectorAll('.mini')[i].click();
 assert.equal(run('style'),i);assert.equal(w.document.querySelectorAll('[aria-pressed=true]').length,1);
 run('state.style=style;state.connected=true;show(6)');
 assert(!w.document.querySelector('#app').textContent.includes('Laptop'));
 assert.equal(w.document.querySelector('.faceBody button').textContent,run('names[state.style]'));
 assert(w.document.querySelector('#app').querySelector('[onclick*="openPage(7)"]'));
 assert.equal(!!w.document.querySelector('.power'),i===0);
 assert(!w.document.querySelector('#app').innerHTML.includes('undefined'));
}
run('show(12);openPage(14);openPage(144)');
assert.deepEqual(calls.pop(),['requestScreen','mirror']);
run('show(23);openPage(145)');
assert.deepEqual(calls.pop(),['requestScreen','record']);
run('report("screenReply",["record",23,""])');
assert.match(w.document.querySelector('#screenState').textContent,/Recording/);
console.log('Six tools, locked privacy and both screen request buttons passed');
run("state.unlocked=false;state.biometric=true;show(7)");
assert.deepEqual(calls.pop(),['bioUnlock']);
run("state.biometric=false;show(7)");
assert.equal(run("!!$('pw')"),true);
console.log("Biometric prompt and password fallback passed");
run('state.unlocked=true;state.style=0;show(27);openPage(0);pickFace(5);back()');
assert.equal(run('current'),27);
assert.equal(run('style'),0);
for(let i=0;i<6;i++){
 run('show(27);openPage(0);pickFace('+i+');openPage(100)');
 assert.deepEqual(calls.pop().slice(0,2),['style',i]);
}
run('show(24);openPage(151);back()');
assert.equal(run('current'),24);
run('back()');
assert.equal(run('current'),12);
run("show(27);openPage(0);$('faceTitle').value='My <light>';openPage(100)");
assert.equal(calls.pop()[3],'My <light>');
run("state.faceTitle='My <light>';show(6)");
assert.equal(w.document.querySelector('.faceBody button').textContent,'My <light>');
assert.match(w.document.querySelector('meta[http-equiv]').content,/img-src data:;/);
run("state.unlocked=true;show(14);openPage(174);readLaptopSession(laptopRequest,{id:'test',image:'AAAA'})");
assert.equal(w.document.getElementById('laptopDisplay').hidden,false);
run("openPage(175)");
assert.equal(run('laptopSessionId'),'');
dom.window.close();
console.log("48 screens, escaped content, timing, three continuous circles and login passed");
