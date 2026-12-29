package com.watchlink.community;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.hardware.camera2.*;
import android.view.*;
import android.widget.*;

final class LockScreen {
  private final MainActivity a;
  private final SharedPreferences prefs;
  private final CameraManager camera;
  private String lens;
  private boolean on, watching;
  private TextView status;
  private Power power;
  View pad;
  OpeningGesture gesture;
  Runnable done;
  private static final String[] STYLES = {"Torch","Link","Wave","Light","Orbit"};
  private static final String[] MARKS = {"⚡","∞","≈","☀","◎"};
  private int type, times, seconds, style;

  LockScreen(MainActivity a) {
    this.a=a;
    prefs=State.prefs(a);
    camera=a.getSystemService(CameraManager.class);
  }

  private final CameraManager.TorchCallback callback=new CameraManager.TorchCallback(){
    public void onTorchModeChanged(String id, boolean enabled) {
      if(id.equals(lens)) {
        on=enabled;
        if(power!=null) {
          power.invalidate();
          power.setContentDescription(on?"Turn torch off":"Turn torch on");
          status.setText(on?"Torch on":"Torch off");
        }
      }
    }
    public void onTorchModeUnavailable(String id) {
      if(id.equals(lens) && status!=null) status.setText("Camera busy");
    }
  };

  void stop() {
    if(watching) camera.unregisterTorchCallback(callback);
    watching=false;
    if(gesture!=null) gesture.count=0;
  }

  void resume() {
    if(power==null || watching) return;
    try {
      for(String id:camera.getCameraIdList()) {
        CameraCharacteristics info=camera.getCameraCharacteristics(id);
        if(Boolean.TRUE.equals(info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)) &&
           Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(info.get(CameraCharacteristics.LENS_FACING))) {
          lens=id;
          camera.registerTorchCallback(callback,new android.os.Handler(a.getMainLooper()));
          watching=true;
          return;
        }
      }
      status.setText("No rear flash");
    } catch(Exception e) {status.setText("Torch unavailable");}
  }

  void toggle() {
    if(power==null) return;
    if(a.checkSelfPermission("android.permission.CAMERA")!=0) {
      a.requestPermissions(new String[]{"android.permission.CAMERA"},81);
      return;
    }
    if(lens==null) resume();
    if(lens!=null) try {camera.setTorchMode(lens,!on);}
    catch(Exception e) {status.setText("Torch unavailable");}
  }

  void clear() {
    stop();
    pad=null;
    gesture=null;
    power=null;
    status=null;
    done=null;
  }

  private int dp(int n){return Ui.dp(a,n);}
  private TextView center(String label,int size,int color) {
    TextView t=Ui.text(a,label,size,color);
    t.setGravity(Gravity.CENTER);
    t.setPadding(0,dp(10),0,dp(10));
    a.panel.addView(t,-1,-2);
    return t;
  }

  private void load(){
    type=prefs.getInt("openingType",5);
    times=prefs.getInt("openingCount",2);
    seconds=prefs.getInt("openingTime",5);
    style=prefs.getInt("face",0);
  }

  void show() {
    clear();
    load();
    a.page("WatchLink");
    a.panel.setGravity(Gravity.CENTER_HORIZONTAL);
    center(MARKS[style]+"  "+STYLES[style],30,Ui.TEXT).setTypeface(Typeface.DEFAULT_BOLD);
    power=new Power(a);
    power.setContentDescription("Turn torch on");
    power.setOnClickListener(v->toggle());
    int size=Math.min(dp(300),a.getResources().getDisplayMetrics().widthPixels-dp(44));
    a.panel.addView(power,size,size);
    status=center("Torch off",23,Ui.TEXT);
    status.setMinHeight(dp(80));
    center(LinkService.connected?"Laptop connected":"WatchLink locked",14,Ui.MUTED);
    Button fallback=Ui.button(a,"Use password",false,a::passwordPage);
    a.panel.addView(fallback,-1,dp(54));
    pad=a.panel;
    gesture=new OpeningGesture(type,times,seconds);
    done=a::passwordPage;
    resume();
  }

  private final class Power extends View {
    Power(Context c){super(c);setFocusable(true);}
    protected void onDraw(Canvas canvas) {
      float r=getWidth()/2f;
      canvas.translate(r,r);
      Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
      p.setShader(new RadialGradient(0,0,r,new int[]{0xff071524,0xff1b2b43,0xff050812,
        on?0xff40ceff:0xff3177a6,0xff142435,0xff74849a,0xff0b1321,Ui.BG},
        new float[]{0,.61f,.69f,.72f,.76f,.80f,.82f,1},Shader.TileMode.CLAMP));
      canvas.drawCircle(0,0,r,p);
      p.setShader(null);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeCap(Paint.Cap.ROUND);
      p.setStrokeWidth(r*.065f);
      p.setColor(on?Color.WHITE:Ui.GOLD);
      float s=r*.29f;
      canvas.drawArc(-s,-s,s,s,-53,286,false,p);
      canvas.drawLine(0,-s*1.24f,0,-s*.16f,p);
    }
  }

  void edit(){load();editor();}

  private void editor(){
    clear();
    a.page("Opening gesture");
    a.text("Try it before saving. You can always use your password.");
    for(int i=0;i<8;i+=2){
      LinearLayout row=new LinearLayout(a);
      a.panel.addView(row);
      for(int j=i;j<i+2;j++){
        final int k=j;
        Button b=Ui.button(a,OpeningGesture.NAMES[k],k==type,()->{type=k;editor();});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(56),1);
        lp.setMargins(dp(3),dp(3),dp(3),dp(3));
        row.addView(b,lp);
      }
    }
    step("Repeats",times,10,true);
    step("Seconds",seconds,60,false);
    a.text("Total time for all repeats. Hold for at least half a second.");
    a.action("Choose a style   "+MARKS[style]+"  "+STYLES[style],()->{
      String[] names=new String[5];
      for(int i=0;i<5;i++) names[i]=MARKS[i]+"   "+STYLES[i];
      new AlertDialog.Builder(a).setTitle("Torch screen").setItems(names,(dialog,i)->{
        style=i;editor();
      }).show();
    });
    a.panel.addView(Ui.button(a,"Try it",true,()->{
      if(type==1 && seconds*2<=times){State.message(a,"Allow more time for the holds");return;}
      practice();
    }),-1,dp(56));
    a.action("Cancel",a::home);
  }

  private void step(String title,int value,int max,boolean count){
    LinearLayout row=new LinearLayout(a);
    row.setGravity(Gravity.CENTER_VERTICAL);
    a.panel.addView(row,-1,dp(62));
    TextView label=Ui.text(a,title+"    "+value,17,Ui.TEXT);
    row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
    for(int delta:new int[]{-1,1}){
      Button b=Ui.button(a,delta<0?"−":"+",false,()->{
        int n=Math.max(1,Math.min(max,(count?times:seconds)+delta));
        if(count) times=n; else seconds=n;
        label.setText(title+"    "+n);
      });
      b.setContentDescription((delta<0?"Decrease ":"Increase ")+title);
      row.addView(b,dp(55),dp(50));
    }
  }

  private void practice(){
    a.page("Try your gesture");
    center(OpeningGesture.NAMES[type]+" × "+times+" in "+seconds+" seconds",18,Ui.TEXT);
    a.text("Use the screen above the buttons. Lift your finger after each repeat.");
    TextView progress=center("Ready",22,Ui.GOLD);
    progress.setBackground(Ui.surface(a,Ui.CARD,24));
    progress.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(180),1));
    a.action("Change gesture",this::editor);
    a.action("Cancel",a::home);
    gesture=new OpeningGesture(type,times,seconds);
    pad=a.panel;
    status=progress;
    done=()->{
      clear();
      a.page("Gesture matched");
      center(OpeningGesture.NAMES[type]+" × "+times+" in "+seconds+" seconds",20,Ui.GOLD);
      a.action("Save and lock",()->{
        prefs.edit().putInt("openingType",type).putInt("openingCount",times)
          .putInt("openingTime",seconds).putInt("face",style).apply();
        a.lock();
      });
      a.action("Change gesture",this::editor);
      a.action("Cancel",a::home);
    };
  }

  private boolean ignore;
  private boolean overButton(View v, MotionEvent event) {
    if (v instanceof ViewGroup) {
      ViewGroup group=(ViewGroup)v;
      for(int i=0;i<group.getChildCount();i++)
        if(overButton(group.getChildAt(i),event))return true;
    }
    Rect rect=new Rect();
    return v.isClickable() && v.getGlobalVisibleRect(rect) &&
      rect.contains((int)event.getRawX(),(int)event.getRawY());
  }

  boolean track(MotionEvent event){
    if(pad==null || gesture==null) return false;
    if(event.getActionMasked()==MotionEvent.ACTION_DOWN)
      ignore=overButton(pad,event) && (type==0 || type==1 || type>=6 || power==null);
    if(event.getPointerCount()>1)ignore=true;
    if(ignore){gesture.count=0;return false;}
    int[] pos=new int[2];
    pad.getLocationOnScreen(pos);
    float d=a.getResources().getDisplayMetrics().density;
    float x=(event.getRawX()-pos[0])/d,y=(event.getRawY()-pos[1])/d;
    long time=event.getEventTime();
    switch(event.getActionMasked()){
      case MotionEvent.ACTION_DOWN: gesture.begin(x,y,time);break;
      case MotionEvent.ACTION_MOVE: gesture.move(x,y);break;
      case MotionEvent.ACTION_CANCEL: gesture.count=0;break;
      case MotionEvent.ACTION_UP:
        if(gesture.end(x,y,time,pad.getWidth()/d,pad.getHeight()/d))return true;
        if(power==null)status.setText(gesture.count+" of "+times);
        break;
    }
    return false;
  }
}
