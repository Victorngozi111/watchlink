package com.watchlink.community;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Icon;
import android.hardware.biometrics.*;
import android.os.*;
import org.json.*;
import java.util.*;

final class PhoneOptions {
  final MainActivity a;
  final ClipboardManager cm;
  CancellationSignal signal;
  boolean syncing, agreedBefore;
  long lastStamp;
  volatile int generation;
  boolean checkScreen;
  PhoneOptions(MainActivity owner){
    a=owner;
    cm=a.getSystemService(ClipboardManager.class);
  }
  void pin(int style,String label){
    ShortcutManager manager=a.getSystemService(ShortcutManager.class);
    if(!manager.isRequestPinShortcutSupported()){a.hint("This launcher doesn’t support shortcuts");return;}
    Bitmap bitmap=Bitmap.createBitmap(192,192,Bitmap.Config.ARGB_8888);
    Canvas canvas=new Canvas(bitmap);
    Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    paint.setShader(new LinearGradient(0,0,180,192,0xff1abfff,0xff0048df,Shader.TileMode.CLAMP));
    canvas.drawRoundRect(0,0,192,192,46,46,paint);
    paint.setShader(null);paint.setColor(Color.WHITE);paint.setStrokeWidth(9);paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
    canvas.translate(96,96);
    switch(style){
      case 0:
        Path torch=new Path();torch.moveTo(-30,-47);torch.lineTo(30,-47);torch.lineTo(30,-18);torch.lineTo(16,-4);
        torch.lineTo(16,44);torch.lineTo(-16,44);torch.lineTo(-16,-4);torch.lineTo(-30,-18);torch.close();
        canvas.drawPath(torch,paint);canvas.drawLine(-30,-29,30,-29,paint);canvas.drawPoint(0,12,paint);break;
      case 1:
        canvas.rotate(-35);canvas.drawRoundRect(-53,-20,0,20,19,19,paint);canvas.drawRoundRect(0,-20,53,20,19,19,paint);break;
      case 2:
        for(int y=-29;y<=29;y+=29){Path wave=new Path();wave.moveTo(-45,y);wave.cubicTo(-12,y-35,12,y+35,45,y);canvas.drawPath(wave,paint);}break;
      case 3:
        canvas.drawCircle(0,0,24,paint);for(int i=0;i<8;i++){canvas.rotate(45);canvas.drawLine(0,40,0,50,paint);}break;
      case 5:canvas.drawCircle(14,-14,23,paint);canvas.drawRoundRect(-49,2,47,40,18,18,paint);break;
      default:canvas.rotate(-30);canvas.drawCircle(0,0,36,paint);canvas.drawOval(-59,-13,59,13,paint);
    }
    String[] names={"Torch","Link","Wave","Light","Orbit","Weather"};
    if(label.trim().isEmpty())label=names[style];
    ShortcutInfo info=new ShortcutInfo.Builder(a,"watchlink-face")
      .setShortLabel(label).setLongLabel(label+" · WatchLink")
      .setIcon(Icon.createWithBitmap(bitmap))
      .setIntent(new Intent(a,MainActivity.class).setAction(Intent.ACTION_VIEW)).build();
    boolean pinned=false;
    for(ShortcutInfo s:manager.getPinnedShortcuts())if("watchlink-face".equals(s.getId()))pinned=true;
    if(pinned){
      a.hint(manager.updateShortcuts(Collections.singletonList(info))?"Shortcut updated":"Try again later");
    }else if(!manager.requestPinShortcut(info,null))a.hint("Your launcher declined the shortcut");
    a.prefs.edit().putString("shortcutLabel",label).apply();
  }
  boolean available(int kind){
    return a.getSystemService(BiometricManager.class).canAuthenticate(kind)==BiometricManager.BIOMETRIC_SUCCESS;
  }
  void biometric(boolean enroll){biometric(enroll,a.prefs.getBoolean("allowStandard",false));}
  void biometric(boolean enroll,boolean standard){
    int kind=standard?BiometricManager.Authenticators.BIOMETRIC_WEAK:BiometricManager.Authenticators.BIOMETRIC_STRONG;
    if(enroll&&!a.unlocked)return;
    if(!enroll&&(a.unlocked||!a.prefs.getBoolean("biometric",false)))return;
    if(!available(kind)){a.hint("Set up a supported biometric in Android settings first");return;}
    if(signal!=null)signal.cancel();
    CancellationSignal attempt=new CancellationSignal();
    signal=attempt;
    int id=a.session;
    new BiometricPrompt.Builder(a).setTitle(enroll?"Enable biometric unlock":"Unlock WatchLink")
      .setAllowedAuthenticators(kind)
      .setNegativeButton(enroll?"Cancel":"Use password",a.getMainExecutor(),(d,w)->{}).build()
      .authenticate(attempt,a.getMainExecutor(),new BiometricPrompt.AuthenticationCallback(){
        public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result){
          if(attempt.isCanceled()||id!=a.session||a.isDestroyed()||a.isFinishing())return;
          if(enroll){a.prefs.edit().putBoolean("biometric",true).putBoolean("allowStandard",standard).apply();a.init(27);}
          else{a.unlocked=true;LinkService.ensure(a);a.init(!a.prefs.contains("openingType")?2:a.paired()?12:9);}
        }
        public void onAuthenticationError(int code,CharSequence error){
          if(!attempt.isCanceled()&&code!=BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED)a.hint(error.toString());
        }
      });
  }
  String syncKey(){
    try{return "autoClip:"+new JSONObject(a.prefs.getString("pairing","")).getString("pin");}
    catch(Exception e){return "";}
  }
  boolean enabled(){String key=syncKey();return !key.isEmpty()&&a.prefs.getBoolean(key,false);}
  void setSync(boolean on){
    String key=syncKey();if(key.isEmpty()){a.emit("page",9);return;}
    a.prefs.edit().putBoolean(key,on).apply();generation++;agreedBefore=false;
    lastStamp=System.currentTimeMillis();a.init(21);poll(true);
  }
  void stop(){
    generation++;agreedBefore=false;checkScreen=false;lastStamp=System.currentTimeMillis();
    if(signal!=null)signal.cancel();
  }
  long stamp(){
    ClipDescription d=cm.getPrimaryClipDescription();
    return d==null?0:d.getTimestamp();
  }
  void poll(boolean once){
    if(!a.unlocked||!a.visible||!a.hasWindowFocus()||!a.paired()||syncing)return;
    boolean sync=enabled();
    if(!once&&!sync&&!checkScreen)return;
    try{
      JSONObject pair=new JSONObject(a.prefs.getString("pairing",""));
      int id=generation;
      JSONObject body=new JSONObject().put("action","sync").put("enabled",sync);
      final long sent=sync?stamp():0;
      android.net.Uri pending=null;
      if(sync&&agreedBefore&&sent>lastStamp){
        ClipDescription d=cm.getPrimaryClipDescription();
        boolean sensitive=d==null||d.getExtras()!=null&&d.getExtras().getBoolean("android.content.extra.IS_SENSITIVE",false);
        if(!sensitive&&d.hasMimeType("image/*"))pending=ImageClipboard.source(cm.getPrimaryClip());
        else if(!sensitive&&d.hasMimeType("text/plain")){
          ClipData c=cm.getPrimaryClip();
          CharSequence t=c==null||c.getItemCount()==0?null:c.getItemAt(0).getText();
          if(t!=null&&t.length()>0&&t.toString().getBytes("UTF-8").length<=32768)body.put("text",t.toString());
        }
      }
      final android.net.Uri image=pending;syncing=true;
      new Thread(()->{
        JSONObject response=null;
        android.net.Uri stored=null;
        try{
          if(image!=null)body.put("image",ImageClipboard.encode(a,image));
          if(id==generation)response=Peers.post(a,pair,"/native/clip",body);
          if(sync&&response!=null&&response.optBoolean("sync")&&response.has("image"))stored=ImageClipboard.store(a,response.getString("image"));
        }catch(Exception ignored){if(image!=null)State.message(a,"Could not sync image. Try Send files.");}
        final android.net.Uri received=stored;
        final JSONObject reply=response;
        a.runOnUiThread(()->{
          syncing=false;
          if(id!=generation||!a.visible||!a.unlocked||!a.hasWindowFocus()||!syncKey().equals("autoClip:"+pair.optString("pin")))return;
          boolean agreed=sync&&enabled()&&reply!=null&&reply.optBoolean("sync");
          agreedBefore=agreed;
          a.emit("live",a.args(agreed,reply==null?"unknown":reply.optString("screen","unknown")));
          if(!sync)return;
          lastStamp=Math.max(lastStamp,sent);
          if(!agreed)return;
          if(received!=null&&stamp()==sent){
            cm.setPrimaryClip(ClipData.newUri(a.getContentResolver(),"WatchLink image",received));lastStamp=stamp();return;
          }
          String text=reply.optString("text","");
          if(!text.isEmpty()&&text.length()<=32768&&stamp()==sent){
            cm.setPrimaryClip(ClipData.newPlainText("WatchLink",text));lastStamp=stamp();
          }
        });
      },"WatchLink foreground exchange").start();
    }catch(Exception ignored){syncing=false;}
  }
}
