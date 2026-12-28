package com.watchlink.community;

import android.content.*;

final class State {

  static boolean requireUnlock;

  static SharedPreferences prefs(Context c) {
    return c.getSharedPreferences("watchlink", Context.MODE_PRIVATE);
  }

  static void message(Context c, String s) {
    new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
      android.widget.Toast.makeText(
        c,
        s,
        android.widget.Toast.LENGTH_LONG
      ).show()
    );
  }
}
