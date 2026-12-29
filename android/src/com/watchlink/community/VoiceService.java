package com.watchlink.community;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.*;
import android.view.KeyEvent;
import java.io.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import org.json.*;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.SpeechService;
import org.vosk.android.RecognitionListener;

public final class VoiceService extends Service implements RecognitionListener {
  static volatile VoiceService active;
  static java.lang.ref.WeakReference<MainActivity> front=new java.lang.ref.WeakReference<>(null);
  static final String CHANNEL="watchlink-voice";
  static final int NOTICE=709, OPEN=710;
  static String status(){return active==null?"Off":active.status;}
  static void report(){
    MainActivity a=front.get();
    if(a!=null&&a.visible)a.emit("voice",status());
  }
  private String status="Preparing offline voice";
  private final ExecutorService worker=Executors.newSingleThreadExecutor();
  private final Handler handler=new Handler(Looper.getMainLooper());
  private Model model;
  private Recognizer recognizer;
  private SpeechService speech;
  private volatile boolean closed;
  private long last;
  private Map<String,String> rules;

  public IBinder onBind(Intent i){return null;}
  private PendingIntent open(Intent target,int id){
    return PendingIntent.getActivity(this,id,target,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  }
  private Notification notice(){
    Intent stop=new Intent(this,VoiceService.class).setAction("stop");
    PendingIntent pi=PendingIntent.getService(this,NOTICE,stop,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    Notification.Builder b=new Notification.Builder(this,CHANNEL)
      .setSmallIcon(R.drawable.watchlink).setContentTitle("WatchLink voice controls")
      .setContentText(status).setOngoing(true).setOnlyAlertOnce(true)

      .setContentIntent(open(new Intent(this,MainActivity.class).putExtra("open_tools",true),NOTICE))
      .addAction(new Notification.Action.Builder(null,"Stop listening",pi).build());
    if(Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
    return b.build();
  }
  public int onStartCommand(Intent intent,int flags,int id){
    if(intent==null||"stop".equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
    if(active!=null)return START_NOT_STICKY;
    NotificationManager nm=getSystemService(NotificationManager.class);
    nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Hands-free commands",NotificationManager.IMPORTANCE_DEFAULT));
    if(!nm.areNotificationsEnabled()||nm.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE){
      State.message(this,"Enable voice notifications to use hands-free mode");stopSelf();return START_NOT_STICKY;
    }
    try{
      startForeground(NOTICE,notice(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
      active=this;report();
      rules=new LinkedHashMap<>(Actions.catalog(this).index.commands);
      rules.putIfAbsent("hey chat","app:com.openai.chatgpt");
      rules.putIfAbsent("open watch link","open");
      rules.putIfAbsent("open watchlink","open");
      rules.putIfAbsent("next music","next");
      rules.putIfAbsent("play music","play");
      rules.putIfAbsent("pause music","pause");
      rules.putIfAbsent("lock watch link","lock");
      rules.putIfAbsent("back","back");
      rules.putIfAbsent("go back","back");
      rules.putIfAbsent("home","home");
      rules.putIfAbsent("go home","home");
      rules.putIfAbsent("minimize","minimize");
      rules.put("lock phone", "phone_lock");
      rules.put("lock my phone", "phone_lock");
      rules.put("stop listening","stop");
      worker.execute(this::prepare);
    }catch(RuntimeException e){fail("Open WatchLink and allow microphone access");}
    return START_NOT_STICKY;
  }
  private void copy(String path,File dest)throws IOException{
    String[] children=getAssets().list(path);
    if(children!=null&&children.length>0){
      if(!dest.isDirectory()&&!dest.mkdirs())throw new IOException();
      for(String name:children)copy(path+"/"+name,new File(dest,name));
    }else{
      try(InputStream in=getAssets().open(path);OutputStream out=new FileOutputStream(dest)){
        byte[] buf=new byte[65536];int n;
        while((n=in.read(buf))>=0)out.write(buf,0,n);
      }
    }
  }
  private void prepare(){
    try{
      File dir=new File(getFilesDir(),"voice-en-015"),ok=new File(dir,"ready");
      if(!ok.isFile()){copy("model",dir);ok.createNewFile();}
      if(closed)return;
      model=new Model(dir.getPath());
      JSONArray phrases=new JSONArray(rules.keySet());phrases.put("[unk]");
      recognizer=new Recognizer(model,16000f,phrases.toString());
      speech=new SpeechService(recognizer,16000f);
      handler.post(()->{
        if(closed)return;
        try{
          if(!speech.startListening(this))throw new IllegalStateException();
          status="Listening on this phone";report();
          getSystemService(NotificationManager.class).notify(NOTICE,notice());
        }catch(RuntimeException e){fail("Microphone busy. Close other voice apps and try again.");}
      });
    }catch(Exception|LinkageError e){handler.post(()->fail("Offline voice could not start. Check microphone access and storage."));}
  }
  private void fail(String reason){if(!closed){State.message(this,reason);stopSelf();}}
  public void onError(Exception e){fail("Listening stopped. Check microphone access.");}
  public void onTimeout(){stopSelf();}
  public void onPartialResult(String raw){}
  public void onFinalResult(String raw){}
  public void onResult(String raw){
    if(closed||active!=this)return;
    try{
      String heard=new JSONObject(raw).optString("text");
      if(heard.contains("[unk]"))return;
      String id=rules.get(CommandIndex.clean(heard));
      if(id==null||SystemClock.elapsedRealtime()-last<850)return;
      last=SystemClock.elapsedRealtime();
      if ("phone_lock".equals(id)) {
        if (!PhoneLock.lock(this)) State.message(this, "Enable Lock phone in WatchLink settings first");
        return;
      }
      if("stop".equals(id)){stopSelf();return;}
      MainActivity a=front.get();
      boolean visible=a!=null&&a.visible&&a.hasWindowFocus()&&a.unlocked;
      if(id.equals("back")){if(visible)a.emit("voiceBack",true);return;}
      if(id.equals("home")||id.equals("minimize")){
        if(visible){a.lock();a.moveTaskToBack(true);}return;
      }
      if(id.equals("lock")){if(visible)a.lock();return;}
      if(id.equals("open")||id.startsWith("app:")){
        Intent target=id.equals("open")?new Intent(this,MainActivity.class).putExtra("open_tools",true):
          getPackageManager().getLaunchIntentForPackage(id.substring(4));
        if(target==null){State.message(this,"That app isn’t installed");return;}
        if(visible){a.startActivity(target);return;}
        getSystemService(NotificationManager.class).notify(OPEN,new Notification.Builder(this,CHANNEL)
          .setSmallIcon(R.drawable.watchlink).setContentTitle(id.equals("open")?"Open WatchLink":id.equals("app:com.openai.chatgpt")?"Open ChatGPT":"Open requested app")
          .setContentText("Tap to open").setAutoCancel(true).setTimeoutAfter(30000)
          .setContentIntent(open(target,OPEN)).build());return;
      }
      if(Arrays.asList("send","receive","history").contains(id)){if(visible)a.execute(heard);return;}
      AudioManager audio=getSystemService(AudioManager.class);
      if(id.equals("volume_down")||id.equals("volume_up")){
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,id.equals("volume_up")?1:-1,AudioManager.FLAG_SHOW_UI);return;
      }
      int key;
      switch(id){
        case "play":key=KeyEvent.KEYCODE_MEDIA_PLAY;break;
        case "pause":key=KeyEvent.KEYCODE_MEDIA_PAUSE;break;
        case "next":key=KeyEvent.KEYCODE_MEDIA_NEXT;break;
        case "previous":key=KeyEvent.KEYCODE_MEDIA_PREVIOUS;break;
        default:return;
      }
      audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));
      audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));
    }catch(Exception e){State.message(this,"Couldn’t run that command");}
  }
  public void onDestroy(){
    closed=true;
    if(active==this)active=null;
    report();
    worker.execute(()->{
      if(speech!=null){speech.cancel();speech.shutdown();}
      if(recognizer!=null)recognizer.close();
      if(model!=null)model.close();
    });
    worker.shutdown();
    getSystemService(NotificationManager.class).cancel(OPEN);
    stopForeground(STOP_FOREGROUND_REMOVE);
    super.onDestroy();
  }
}
