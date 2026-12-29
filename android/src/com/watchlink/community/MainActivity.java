package com.watchlink.community;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;

import android.view.*;
import android.webkit.*;
import java.util.*;
import org.json.*;

public class MainActivity extends PanelActivity {
  interface Job { String run() throws Exception; }
  interface Work { Object run() throws Exception; }
  interface Result { void accept(Object value) throws Exception; }

  WebView view;
  SharedPreferences prefs;
  boolean unlocked, picking, ready, checking, shortcut, visible;
  int session;
  long retry;
  Scanner scanner;

  LockScreen torch;
  PhoneOptions options;
  List<JSONObject> nearby = new ArrayList<>();
  JSONArray jobs, apps;
  ArrayList<Uri> files;
  Uri tree;
  String clip;
  Uri clipImage;
  Transfers.Control task;
  final Runnable poll=new Runnable(){
    public void run(){
      if(!visible||isDestroyed())return;
      if(unlocked){emit("status",LinkService.connected);options.poll(false);}
      view.postDelayed(this,2500);
    }
  };

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    if(android.os.Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::onBackPressed);
    prefs=State.prefs(this);
    torch=new LockScreen(this);options=new PhoneOptions(this);
    shortcut=getIntent().getBooleanExtra("open_tools",false);
    view=new WebView(this);
    view.setBackgroundColor(Ui.BG);
    view.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    WebSettings s=view.getSettings();
    s.setAllowFileAccess(false);
    s.setAllowContentAccess(false);
    s.setBlockNetworkLoads(true);
    s.setJavaScriptEnabled(true);
    s.setCacheMode(WebSettings.LOAD_NO_CACHE);
    view.setWebViewClient(new WebViewClient(){
      public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
    });
    view.addJavascriptInterface(new Bridge(),"Phone");
    setContentView(view);
    view.setOnApplyWindowInsetsListener((v,i)->{
      android.graphics.Insets b1=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime()|WindowInsets.Type.displayCutout());
      v.setPadding(b1.left,b1.top,b1.right,b1.bottom);
      return i;
    });
    try {
      String html=asset("index.html").replace("<script src=\"app.js\"></script>","<script>"+asset("app.js")+"</script>");
      view.loadDataWithBaseURL("https://watchlink.invalid/",html,"text/html","UTF-8",null);
    } catch(Exception e){State.message(this,"Could not load WatchLink");finish();}
    ShortcutManager shortcuts=getSystemService(ShortcutManager.class);
    shortcuts.removeDynamicShortcuts(Collections.singletonList("unlock"));
    for(ShortcutInfo pinned:shortcuts.getPinnedShortcuts()){
      if(pinned.getId().equals("start-screen")&&pinned.isEnabled()){
        shortcuts.disableShortcuts(Collections.singletonList("start-screen"));
        break;
      }
    }
  }

  String asset(String path)throws Exception{
    try(java.io.InputStream in=getAssets().open(path); java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
      byte[] buf=new byte[8192];int n;
      while((n=in.read(buf))!=-1)out.write(buf,0,n);
      return out.toString("UTF-8");
    }
  }
  protected void onNewIntent(Intent i){
    super.onNewIntent(i);
    if(i.getBooleanExtra("open_tools",false)&&!unlocked){shortcut=true;lock();}
  }
  protected void onResume(){
    super.onResume();visible=true;VoiceService.front=new java.lang.ref.WeakReference<>(this);VoiceService.report();torch.resume();view.postDelayed(poll,1500);
    if(ready&&unlocked)emit("status",LinkService.connected);
    if(ready&&!unlocked&&shortcut)lock();
  }
  protected void onPause(){
    visible=false;view.removeCallbacks(poll);
    if(scanner!=null)scanner.dialog.dismiss();

    super.onPause();
  }
  protected void onStop(){
    super.onStop();torch.stop();options.stop();
    if(!picking)lock();
  }
  protected void onDestroy(){
    options.stop();session++;ready=false;torch.stop();view.removeJavascriptInterface("Phone");view.destroy();super.onDestroy();
  }
  public void onBackPressed(){if(ready)view.evaluateJavascript("back()",null);else finish();}
  void emit(String op,Object data){
    if(!ready||isFinishing()||isDestroyed())return;
    String raw=JSONObject.quote(String.valueOf(data));
    if(!(data instanceof String))raw=String.valueOf(data);
    view.evaluateJavascript("report("+JSONObject.quote(op)+","+raw+")",null);
  }
  JSONArray args(Object... values){JSONArray arr=new JSONArray();for(Object v:values)arr.put(v);return arr;}
  void hint(String message){State.message(this,message);}
  void fail(String msg,int page){emit("fail",args(msg,page));}
  private void applyAppearance(int face){
    if(face<0 || face>5)throw new IllegalArgumentException("Unknown start screen");
    int target=face+1;
    if(options.launcherStyle()!=target)options.changeLauncher(target);
  }

  void init(int page){
    try{
      JSONObject s=new JSONObject().put("voice",VoiceService.status()).put("unlocked",unlocked).put("configured",prefs.contains("openingType"))
        .put("biometric",prefs.getBoolean("biometric",false)).put("light",torch.on).put("connected",unlocked&&LinkService.connected)
        .put("faceTitle",prefs.getString("faceTitle","")).put("style",prefs.getInt("face",0)).put("type",prefs.getInt("openingType",5))
        .put("count",prefs.getInt("openingCount",3)).put("seconds",Math.max(5,prefs.getInt("openingTime",9)))
        .put("name",unlocked?prefs.getString("displayName",Build.MODEL):Build.MODEL);
      if(unlocked){
        s.put("autoClip",options.enabled()).put("launcher",options.launcherStyle()).put("phoneLock",PhoneLock.isEnabled(this)).put("rules",Actions.rules(this)).put("auto",prefs.getBoolean("autoReceive",false)).put("backup",prefs.contains("photoTree"));
        if(paired())s.put("laptop",new JSONObject(prefs.getString("pairing","")).optString("name","Laptop"));
      }
      emit("init",args(s,page));
    }catch(Exception e){hint("Unable to read device settings");}
  }
  boolean paired(){return !prefs.getString("pairing","").isEmpty();}
  void lock(){
    options.stop();session++;unlocked=false;clipImage=null;clip=null;tree=null;files=null;jobs=null;apps=null;nearby=new ArrayList<>();
    if(!ready)return;
    init(!prefs.contains("toolsPassword")?0:shortcut||!prefs.contains("openingType")?7:6);
    shortcut=false;
  }
  void password(String op,JSONArray a)throws Exception{
    boolean create=op.equals("create"),change=op.equals("change");
    if(checking||SystemClock.elapsedRealtime()<retry){fail("Wait a moment before trying again",change?28:create?1:7);return;}
    String pw=a.getString(1),old=a.optString(2);
    if(pw.isEmpty()||create==prefs.contains("toolsPassword")){lock();return;}
    int id=session;checking=true;
    new Thread(()->{
      try{
        boolean correct=create||Passwords.matches(this,"toolsPassword",change?old:pw);
        String hash=correct&&(create||change)?Passwords.encode(pw):null;
        runOnUiThread(()->{
          checking=false;
          if(id!=session)return;
          if(!visible){lock();return;}
          if(!correct){retry=SystemClock.elapsedRealtime()+1200;if(change)fail("Current password didn’t match",28);else emit("page",44);return;}
          if(hash!=null){
            SharedPreferences.Editor e=prefs.edit().putString("toolsPassword",hash);
            if(create)e.putInt("face",a.optInt(3)).putString("displayName",a.optString(4)).putString("faceTitle",a.optString(5));
            if(!e.commit()){fail("Couldn’t save the password",change?28:1);return;}
          }
          if(create)applyAppearance(a.optInt(3));
          unlocked=true;
          LinkService.ensure(this);
          init(change?27:!prefs.contains("openingType")?2:paired()?12:9);
        });
      }catch(Exception e){runOnUiThread(()->{checking=false;if(session==id)lock();});}
    },"Verify password").start();
  }

  final class Bridge {
    @JavascriptInterface public void post(String json){
      runOnUiThread(()->{
        if(isDestroyed()||isFinishing())return;
        try{dispatch(new JSONArray(json));}catch(Exception e){if(unlocked)fail("Try that again",12);else lock();}
      });
    }
  }
  void dispatch(JSONArray a)throws Exception{
    String op=a.getString(0);
    if(op.equals("bioUnlock")&&!visible){shortcut=true;return;}
    if(op.equals("ready")){ready=true;lock();return;}
    if(!visible&&!op.equals("capturePage"))return;
    switch(op){
      case "capturePage":{
        int n=a.getInt(1);
        if(n==6||unlocked&&(n==12||n==14||n==23||n==27))getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        return;
      }
      case "pulse":view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);return;
      case "lock":lock();return;
      case "exit":finish();return;
      case "hint":hint(a.getString(1));return;
      case "voiceOff":stopVoice();return;
      case "weather":
        if(!unlocked&&prefs.getInt("face",0)==5){
          try{startActivity(new Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY,"weather forecast"));}
          catch(ActivityNotFoundException ex){hint("No search app installed");}
        }
        return;
      case "torch":
        if(checkSelfPermission(android.Manifest.permission.CAMERA)!=0){
          if(!a.optBoolean(1))emit("page",5);
          else requestPermissions(new String[]{android.Manifest.permission.CAMERA},81);
        }else torch.toggle();
        return;
      case "bioUnlock":options.biometric(false);return;
      case "create":case "verify":password(op,a);return;
    }
    if(!unlocked){lock();return;}
    switch(op){
      case "change":password(op,a);break;
      case "toggleBio":
        if(prefs.getBoolean("biometric",false)){prefs.edit().putBoolean("biometric",false).apply();init(27);}
        else options.biometric(true,a.optBoolean(1));
        break;
      case "syncSetting":options.setSync(a.getBoolean(1));break;
      case "laptopSession": {
        JSONObject data=a.getJSONObject(1);
        int request=a.getInt(2);
        work(()->{
          try {
            JSONObject peer=new JSONObject(prefs.getString("pairing",""));
            return Peers.post(this,peer,"/native/laptop-session",data);
          } catch(Exception e) {
            return new JSONObject().put("error","Laptop sharing ended. Connect to an updated laptop and try again.");
          }
        },reply->emit("laptopSession",args(request,reply)),14);
        break;
      }
      case "requestScreen":{
        String mode=a.getString(1);
        if(!mode.equals("mirror")&&!mode.equals("record"))return;
        int page=mode.equals("record")?23:14;
        JSONObject peer=new JSONObject(prefs.getString("pairing",""));
        work(()->Peers.post(this,peer,"/native/screen-request",new JSONObject().put("mode",mode)),raw->{
          JSONObject reply=(JSONObject)raw;
          emit("screenReply",args(reply.optString("screen","unknown"),page,reply.optString("message")));
        },page);
        break;
      }
      case "watchScreen":options.checkScreen=a.getBoolean(1);if(options.checkScreen)options.poll(true);break;
      case "phoneLock":
        startActivity(PhoneLock.isEnabled(this)
          ? new Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
          : PhoneLock.approval(this));
        break;
      case "status":emit("status",LinkService.connected);break;
      case "style":
        int face=a.getInt(1);
        String display=a.getString(2);
        applyAppearance(face);
        prefs.edit().putInt("face",face).putString("displayName",display).putString("faceTitle",a.optString(3)).apply();init(27);break;
      case "gesture":
        int k=a.getInt(1),n=a.getInt(2),s=a.getInt(3);
        if(k<0||k>7||n<1||n>10||s<5||s>60)throw new IllegalArgumentException();
        prefs.edit().putInt("openingType",k).putInt("openingCount",n).putInt("openingTime",s).apply();lock();break;
      case "scan":scan();break;
      case "discover":discover(null);break;
      case "activate":case "pair":pair(a.getInt(1),a.optString(2));break;
      case "reconnect":LinkService.ensure(this);LinkService.reconnect();work(()->{Peers.refreshAddress(this);return Peers.reportNow(this);},ok->{LinkService.connected=(boolean)ok;init((boolean)ok?12:45);},45);break;
      case "forget":forget();break;
      case "files":pick();break;
      case "folder":pickFolder(21);break;
      case "photos":if(!paired())emit("page",9);else pickFolder(22);break;
      case "send":{ArrayList<Uri> selected=files;files=null;if(selected!=null)transfer(()->Transfers.send(this,selected,null));break;}
      case "zip":{Uri uri=tree;tree=null;if(uri!=null)transfer(()->Sharing.folder(this,uri));break;}
      case "backup":enableBackup();break;
      case "stopBackup":PhotoBackup.stop(this);init(22);break;
      case "auto":background(a.getBoolean(1));init(27);break;
      case "inbox":work(this::inbox,v->emit("inbox",v),15);break;
      case "receive":receive();break;
      case "jobs":history();break;
      case "job":job(jobs.getJSONObject(a.getInt(1)));break;
      case "active":case "pause":case "cancel":
        if(task==null){history();break;}
        if(op.equals("cancel")){task.cancel();task.paused=false;return;}
        if(op.equals("pause"))task.paused=!task.paused;
        emit("begin",task.paused);progress();break;
      case "clipboard":
        ClipData c=getSystemService(ClipboardManager.class).getPrimaryClip();
        clipImage=ImageClipboard.source(c);clip=null;
        if(clipImage!=null){emit("clip",args("Image from your phone",33,true));break;}
        CharSequence t=c==null||c.getItemCount()==0?null:c.getItemAt(0).getText();
        if(t==null||t.length()==0){hint("Copy text or an image first");break;}
        clip=t.toString();if(clip.getBytes("UTF-8").length>32768){clip=null;hint("Choose up to 32 KB of text");break;}
        emit("clip",args(clip,33));break;
      case "read":work(()->{
        JSONObject j=Peers.post(this,null,"/native/clip",new JSONObject().put("action","read"));
        if(j.has("image"))return ImageClipboard.store(this,j.getString("image"));
        return j.optString("text","");
      },v->{
        clipImage=v instanceof Uri?(Uri)v:null;clip=v instanceof String?(String)v:null;
        if(clipImage!=null)emit("clip",args("Image from your laptop",34,true));
        else if(clip.isEmpty())fail("Send text or an image from your laptop first",21);
        else emit("clip",args(clip,34));
      },21);break;
      case "push":String value=clip;Uri picture=clipImage;clipImage=null;clip=null;
        transfer(()->{
          if(picture!=null)Peers.post(this,null,"/native/clip",new JSONObject().put("action","send").put("image",ImageClipboard.encode(this,picture)));
          else Sharing.clip(this,"send",value);
          return "Choose Copy from phone on your laptop";
        });break;
      case "copy":
        if(clipImage!=null||clip!=null)getSystemService(ClipboardManager.class).setPrimaryClip(clipImage!=null?ClipData.newUri(getContentResolver(),"WatchLink image",clipImage):ClipData.newPlainText("WatchLink",clip));
        clipImage=null;clip=null;emit("page",39);break;
      case "sendText":String note=a.getString(1);transfer(()->Transfers.send(this,new ArrayList<>(),note));break;
      case "execute":execute(a.getString(1));break;
      case "apps":listApps();break;
      case "rule":case "delete":saveRule(a);break;
      case "speak":speak();break;
      case "stopVoice":stopVoice();break;
    }
  }

  void work(Work job,Result callback,int fallback){
    int id=session;
    new Thread(()->{
      try{
        Object value=job.run();
        runOnUiThread(()->{
          if(id!=session||!unlocked)return;
          try{callback.accept(value);}catch(Exception e){fail("Couldn’t finish that action",fallback);}
        });
      }catch(Exception e){
        runOnUiThread(()->{if(id==session&&unlocked)fail("Check the laptop connection and try again",fallback);});
      }
    },"WatchLink request").start();
  }
  void scan(){
    if(checkSelfPermission(android.Manifest.permission.CAMERA)!=0){
      requestPermissions(new String[]{android.Manifest.permission.CAMERA},71);return;
    }
    if(torch.on)torch.toggle();
    scanner=new Scanner(this,fields->{if(unlocked){emit("page",10);hint("Finding laptop");discover(fields);}});
  }
  @SuppressWarnings("unchecked")
  void discover(String[] fields){
    work(()->Peers.discover(this),v->{
      List<JSONObject> found=(List<JSONObject>)v;
      JSONArray saved=Peers.saved(this),list=new JSONArray();
      nearby=new ArrayList<>();
      for(int i=0;i<saved.length();i++){
        JSONObject old=saved.getJSONObject(i);
        for(Iterator<JSONObject> it=found.iterator();it.hasNext();){
          JSONObject f=it.next();
          if(ReconnectPolicy.sameLaptop(old.optString("id"),old.optString("pin"),f.optString("id"),f.optString("pin"))){
            old.put("url",f.getString("url"));it.remove();
          }
        }
        nearby.add(old);
      }
      for(JSONObject fresh:found){fresh.remove("token");nearby.add(fresh);}
      int match=-1;
      for(JSONObject f:nearby){
        String pin=f.getString("pin");
        if(fields!=null&&pin.equals(fields[1]))match=list.length();
        list.put(new JSONObject().put("name",f.optString("name","Laptop")).put("pin",pin.substring(0,10)).put("saved",f.has("token")));
      }
      if(list.length()==0||fields!=null&&match<0){emit("page",45);return;}
      if(match>=0&&nearby.get(match).has("token"))pair(match,"");
      else emit("nearby",args(list,match,fields==null?"":fields[2]));
    },45);
  }
  void pair(int index,String digits)throws Exception{
    options.stop();JSONObject peer=new JSONObject(nearby.get(index).toString());
    if(!peer.has("token")&&!digits.matches("[0-9]{6}")){emit("page",9);return;}
    if(peer.has("token"))hint("Connecting");
    work(()->{
      if(!peer.has("token")){
        JSONObject reply=Peers.post(this,peer,"/native/pair",Peers.metadata(this).put("code",digits));
        peer.put("token",reply.getString("token"));
      }
      synchronized(Transfers.MUTEX){Transfers.savePairing(this,peer.toString());}
      return Peers.reportNow(this);
    },ok->{LinkService.connected=(boolean)ok;LinkService.ensure(this);LinkService.reconnect();init((boolean)ok?12:45);},9);
  }
  void forget()throws Exception{
    if(TransferDialog.busy.get()){hint("Finish the transfer first");return;}
    String id=new JSONObject(prefs.getString("pairing","")).getString("id");
    JSONArray saved=Peers.saved(this),next=new JSONArray();
    for(int i=0;i<saved.length();i++)if(!id.equals(saved.getJSONObject(i).optString("id")))next.put(saved.get(i));
    options.stop();prefs.edit().remove(options.syncKey()).apply();background(false);LinkService.connected=false;
    prefs.edit().remove("pairing").putString("laptops",next.toString()).apply();init(9);
  }
  void background(boolean enable){
    prefs.edit().putBoolean("autoReceive",enable).apply();
    if(enable){
      if(Build.VERSION.SDK_INT>=33)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},4);
      LinkService.ensure(this);LinkService.reconnect();
    }else{PhotoBackup.stop(this);stopService(new Intent(this,LinkService.class));}
  }
  void enableBackup()throws Exception{
    if(tree==null||!paired()){emit("page",9);return;}
    getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
    prefs.edit().putString("photoTree",tree.toString())
      .putString("photoPin",new JSONObject(prefs.getString("pairing","")).getString("pin"))
      .putLong("photoSince",System.currentTimeMillis()).apply();
    tree=null;background(true);init(22);
  }
  JSONArray inbox()throws Exception{
    javax.net.ssl.HttpsURLConnection conn=Transfers.connection(this,"/native/inbox","GET");
    try{
      JSONArray all=new JSONArray(Transfers.response(conn)),names=new JSONArray();
      for(int i=0;i<all.length();i++)names.put(all.getJSONObject(i).getString("name"));
      return names;
    }finally{conn.disconnect();}
  }
  void history(){
    jobs=Jobs.all(this);JSONArray list=new JSONArray();
    try{
      for(int i=0;i<jobs.length();i++){
        JSONObject j=jobs.getJSONObject(i);
        list.put(new JSONObject().put("name",j.optString("name")).put("state",j.optString("state"))
          .put("complete","complete".equals(j.optString("state"))));
      }
      emit("jobs",args(list,task!=null));
    }catch(Exception e){hint("Couldn’t load history");}
  }
  void job(JSONObject j)throws Exception{
    if("complete".equals(j.optString("state"))){
      Uri uri=Uri.parse(j.optString("uri",j.optString("source")));
      if(!"content".equals(uri.getScheme())){hint("Open this file in its original app");return;}
      String mime=getContentResolver().getType(uri);
      startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime==null?"*/*":mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }else if(j.has("size"))transfer(()->Jobs.retry(this,j));
    else hint("Send this file again to retry");
  }
  void progress(){
    if(!unlocked||task==null)return;
    Transfers.Progress p=Transfers.current;
    int pct=p.total>0?(int)Math.min(100,p.done*100/p.total):0;
    emit("transfer",args(p.stage+" "+p.name,TransferDialog.bytes(p.done)+(p.total>0?" of "+TransferDialog.bytes(p.total):""),pct));
  }
  void transfer(Job job){
    if(!paired()){emit("page",9);return;}
    if(task!=null){hint("Finish the current transfer first");return;}
    task=new Transfers.Control();
    Transfers.Control control=task;
    emit("begin",false);
    TransferDialog.waiting.incrementAndGet();
    new Thread(()->{
      boolean acquired=false,ok=false;
      String message="Transfer cancelled";
      try{
        while(!control.cancelled&&!(acquired=TransferDialog.busy.compareAndSet(false,true)))Thread.sleep(200);
        if(acquired){
          TransferDialog.active=control;Transfers.control.set(control);
          Transfers.observe((stage,name,done,total)->{
            LinkService svc=LinkService.instance;
            if(svc!=null)svc.update(stage+" / "+name,done,total,false);
            runOnUiThread(this::progress);
          });
          message=job.run();ok=true;
        }
      }catch(Exception e){if(!control.cancelled)message="Check the connection and retry in transfer history";}
      finally{
        TransferDialog.waiting.decrementAndGet();
        if(acquired){
          Transfers.observe(null);Transfers.control.remove();TransferDialog.active=null;TransferDialog.busy.set(false);
          LinkService svc=LinkService.instance;
          if(svc!=null)svc.update("Connected",0,-1,true);
        }
      }
      JSONArray result=args(ok,message);
      runOnUiThread(()->{task=null;if(unlocked)emit("finish",result);});
    },"WatchLink transfer").start();
  }
  void listApps(){
    work(()->{
      JSONArray out=new JSONArray();
      List<ResolveInfo> list=getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0);
      list.sort(new ResolveInfo.DisplayNameComparator(getPackageManager()));
      for(ResolveInfo r:list)out.put(new JSONObject().put("name",r.loadLabel(getPackageManager()).toString()).put("pkg",r.activityInfo.packageName));
      return out;
    },v->{apps=(JSONArray)v;emit("apps",apps);},24);
  }
  void saveRule(JSONArray a)throws Exception{
    JSONArray rows=Actions.rules(this);int i=a.getInt(1);
    if(a.getString(0).equals("delete"))rows.remove(i);
    else{
      String phrase=a.getString(2).trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," "),action=a.getString(3);
      if(!phrase.matches("[a-z' ]{2,60}")){hint("Use a short English phrase");return;}
      for(int j=0;j<rows.length();j++)if(i!=j&&rows.getJSONObject(j).getString("phrase").equals(phrase)){hint("Phrase already used");return;}
      JSONObject rule=new JSONObject().put("phrase",phrase).put("action",action);
      if(i<0)rows.put(rule);else rows.put(i,rule);
    }
    Actions.save(this,rows);if(VoiceService.active!=null){stopVoice();hint("Restart listening to use the new phrases");}emit("rules",rows);
  }
  void stopVoice(){stopService(new Intent(this,VoiceService.class));}
  void receive(){transfer(()->Transfers.receive(this));}
  public void onRequestPermissionsResult(int code,String[] names,int[] results){
    super.onRequestPermissionsResult(code,names,results);
    boolean allowed=results.length>0&&results[0]==0;
    if(code==81){if(allowed)torch.toggle();else emit("page",47);}
    if(!unlocked)return;
    if(code==71){if(allowed)scan();else fail("Use the six digits instead",9);}
    if(code==3||code==82){if(allowed)speak();else fail("Allow microphone and notification access to start hands-free mode",24);}
    if(code==4&&!allowed)hint("Notifications are off");
  }

  void pick() {
    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
      .setType("*/*")
      .addCategory(Intent.CATEGORY_OPENABLE)
      .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
    picking = true;
    startActivityForResult(i, 20);
  }

  void pickFolder(int code) {
    picking = true;
    startActivityForResult(
      new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
        Intent.FLAG_GRANT_READ_URI_PERMISSION |
          Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
      ),
      code
    );
  }

  protected void onActivityResult(int code,int result,Intent data){
    super.onActivityResult(code,result,data);
    picking=false;
    if(!unlocked||data==null||result!=RESULT_OK)return;
    if((code==21||code==22)&&data.getData()!=null){
      tree=data.getData();
      String label=tree.getLastPathSegment();
      emit("files",args(label==null?"Folder":label.substring(label.lastIndexOf(58)+1),code==21?32:36));
      return;
    }
    if (code != 20 || !unlocked || data == null || result != RESULT_OK) return;
    files = new ArrayList<>();
    if (data.getClipData() != null) for (
      int i = 0;
      i < data.getClipData().getItemCount();
      i++
    ) files.add(data.getClipData().getItemAt(i).getUri());
    else if (data.getData() != null) files.add(data.getData());
    for (Uri file : files)
      try {
        getContentResolver().takePersistableUriPermission(
          file,
          Intent.FLAG_GRANT_READ_URI_PERMISSION
        );
      } catch (SecurityException ignored) {}
    if(files.isEmpty())return;
    String name=files.size()+" files";
    if(files.size()==1)try(android.database.Cursor cursor=getContentResolver().query(files.get(0),new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
      if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);
    }catch(Exception ignored){}
    emit("files",args(name,16));
  }

  void execute(String words) {
    if (!unlocked) return;
    String id = Actions.catalog(this).index.commands.get(
      CommandIndex.clean(words)
    );
    if (id == null) {
      State.message(
        this,
        "No matching command. Check your phrases in Edit commands."
      );
      return;
    }
    switch (id) {
      case "send":
        pick();
        return;
      case "receive":
        receive();
        return;
      case "history":
        history();
        return;
      case "lock":
        lock();
        return;
    }
    if (id.startsWith("app:")) {
      Intent launch = getPackageManager().getLaunchIntentForPackage(
        id.substring(4)
      );
      if (launch != null) startActivity(launch);
      else State.message(this, "App unavailable");
      return;
    }
    AudioManager audio = getSystemService(AudioManager.class);
    if (id.startsWith("volume_")) {
      audio.adjustStreamVolume(
        AudioManager.STREAM_MUSIC,
        id.equals("volume_up") ? 1 : -1,
        AudioManager.FLAG_SHOW_UI
      );
      return;
    }
    int key = id.equals("play")
      ? KeyEvent.KEYCODE_MEDIA_PLAY
      : id.equals("pause")
        ? KeyEvent.KEYCODE_MEDIA_PAUSE
        : id.equals("next")
          ? KeyEvent.KEYCODE_MEDIA_NEXT
          : KeyEvent.KEYCODE_MEDIA_PREVIOUS;
    audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
    audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
  }

  void speak(){
    if(!visible||!unlocked)return;
    if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0){
      requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},82);return;
    }
    if(checkSelfPermission("android.permission.RECORD_AUDIO")!=0){
      requestPermissions(new String[]{"android.permission.RECORD_AUDIO"},3);return;
    }
    try{
      startForegroundService(new Intent(this,VoiceService.class));
      emit("page",24);
    }catch(RuntimeException e){fail("Could not start voice controls. Check microphone access.",24);}
  }
}
