package com.watchlink.community;

import android.hardware.camera2.*;

final class LockScreen {
  final MainActivity a;
  final CameraManager camera;
  boolean on,watching;
  String lens;
  LockScreen(MainActivity owner){
    a=owner;
    camera=a.getSystemService(CameraManager.class);
  }
  final CameraManager.TorchCallback callback=new CameraManager.TorchCallback(){
    public void onTorchModeChanged(String id,boolean enabled){
      if(id.equals(lens)){
        on=enabled;
        a.emit("light",enabled);
      }
    }
    public void onTorchModeUnavailable(String id){
      if(id.equals(lens)){on=false;a.emit("light",false);}
    }
  };
  void resume(){
    if(watching)return;
    try{
      for(String id:camera.getCameraIdList()){
        CameraCharacteristics info=camera.getCameraCharacteristics(id);
        if(Boolean.TRUE.equals(info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)) &&
          Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(info.get(CameraCharacteristics.LENS_FACING))){
          lens=id;
          camera.registerTorchCallback(callback,new android.os.Handler(a.getMainLooper()));
          watching=true;
          return;
        }
      }
    }catch(Exception ignored){}
  }
  void stop(){if(watching)camera.unregisterTorchCallback(callback);watching=false;}
  void toggle(){
    if(lens==null)resume();
    if(lens==null){a.hint("No rear flash available");return;}
    try{camera.setTorchMode(lens,!on);}
    catch(Exception e){a.hint("The camera is busy. Try again");}
  }
}
