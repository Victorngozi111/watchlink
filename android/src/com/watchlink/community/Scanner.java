package com.watchlink.community;

import android.app.*;
import android.hardware.Camera;
import android.view.*;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

@SuppressWarnings("deprecation")
final class Scanner implements SurfaceHolder.Callback, Camera.PreviewCallback {

  final Activity owner;
  final java.util.function.Consumer<String[]> accept;
  final AlertDialog dialog;
  Camera camera;
  boolean reading;

  Scanner(DevicesActivity a) { this(a,a::scanned); }

  Scanner(Activity a, java.util.function.Consumer<String[]> handler) {
    accept=handler;
    owner = a;
    SurfaceView preview = new SurfaceView(a);
    preview.getHolder().addCallback(this);
    dialog = new AlertDialog.Builder(a)
      .setTitle("Scan the code on your laptop")
      .setView(preview)
      .setNegativeButton("Cancel", null)
      .create();
    dialog.setOnDismissListener(d -> close());
    dialog.show();
    dialog
      .getWindow()
      .setLayout(
        -1,
        (int) (a.getResources().getDisplayMetrics().heightPixels * .72)
      );
  }

  void close() {
    if (camera != null) {
      camera.setPreviewCallback(null);
      camera.stopPreview();
      camera.release();
      camera = null;
    }
  }

  public void surfaceCreated(SurfaceHolder surface) {
    try {
      camera = Camera.open();
      Camera.Parameters p = camera.getParameters();
      if (
        p
          .getSupportedFocusModes()
          .contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)
      ) {
        p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
        camera.setParameters(p);
      }
      camera.setDisplayOrientation(90);
      camera.setPreviewDisplay(surface);
      camera.startPreview();
      camera.setOneShotPreviewCallback(this);
    } catch (Exception e) {
      dialog.dismiss();
      State.message(owner, "Camera unavailable. Use the six digits instead");
    }
  }

  public void surfaceChanged(SurfaceHolder s, int f, int w, int h) {}

  public void surfaceDestroyed(SurfaceHolder s) {
    close();
  }

  public void onPreviewFrame(byte[] data, Camera source) {
    if (camera != source || reading) return;
    reading = true;
    Camera.Size size = source.getParameters().getPreviewSize();
    new Thread(() -> {
      String value = "";
      try {
        PlanarYUVLuminanceSource plane = new PlanarYUVLuminanceSource(
          data,
          size.width,
          size.height,
          0,
          0,
          size.width,
          size.height,
          false
        );
        value = new QRCodeReader()
          .decode(new BinaryBitmap(new HybridBinarizer(plane)))
          .getText();
      } catch (Exception ignored) {}
      String code = value;
      owner.runOnUiThread(() -> {
        reading = false;
        if (camera != source || !dialog.isShowing()) return;
        if (code.matches("WL1:[a-f0-9]{64}:[0-9]{6}")) {
          dialog.dismiss();
          accept.accept(code.split(":"));
        } else source.setOneShotPreviewCallback(this);
      });
    }, "Read pairing code").start();
  }
}
