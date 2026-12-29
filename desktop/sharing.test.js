const {test}=require("node:test");
const assert=require("node:assert/strict");
const {sharing,drop}=require("./sharing");
const fs=require("node:fs"),os=require("node:os"),path=require("node:path");
function fixture(t){
 const folder=fs.mkdtempSync(path.join(os.tmpdir(),"wl-share-"));
 t.after(()=>fs.rmSync(folder,{recursive:true,force:true}));
 let id="a",text="old",reads=0;
 const items=[];
 const api={selected:()=>({id}),select:k=>{id=k},bridge:{enqueue:files=>items.push(...files)}};
 const prefs=sharing(folder,{readText:()=>{reads++;return text},writeText:v=>{text=v}},()=>id,()=>"idle");
 return {api,prefs,items,reads:()=>reads,write:v=>{text=v},read:()=>text};
}
test("Drops need approval unless this particular phone opted in",async t=>{
 const {api,prefs,items}=fixture(t), v={files:[__filename],phone:"a"};
 await drop(api,prefs,v,async()=>false);assert.equal(items.length,0);
 await drop(api,prefs,v,async()=>true);assert.equal(items.length,1);
 await assert.rejects(drop(api,prefs,v,async()=>{api.select("b");return true}));
 api.select("a");prefs.set("a","automatic",true);
 await drop(api,prefs,v,()=>assert.fail());
 assert.equal(items.length,2);
 api.select("b");await assert.rejects(drop(api,prefs,v,()=>true));
 assert.equal(prefs.current("b").automatic,false);
});
test("Clipboard needs consent at both ends, skips existing text and never echoes",t=>{
 const {api,prefs,reads,write,read}=fixture(t);
 const send=(text,enabled=true)=>prefs.exchange("a",{enabled,text});
 send("secret");assert.equal(reads(),0);
 prefs.set("a","sync",true);send("",false);assert.equal(reads(),0);
 assert.equal(send().text,undefined);
 write("new");assert.equal(send().text,"new");assert.equal(send().text,undefined);
 send("reply");assert.equal(read(),"reply");assert.equal(send().text,undefined);
 api.select("b");send("bad");assert.equal(read(),"reply");
});
