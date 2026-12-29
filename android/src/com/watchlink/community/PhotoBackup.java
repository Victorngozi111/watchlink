package com.watchlink.community;

import android.content.*;
import android.database.Cursor;
import android.net.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import org.json.JSONObject;

final class PhotoBackup {

  static long last;

  static void stop(Context c) {
    SharedPreferences prefs = State.prefs(c);
    String uri = prefs.getString("photoTree", "");
    prefs.edit().remove("photoTree").remove("photoPin").apply();
    if (!uri.isEmpty()) try {
      c.getContentResolver().releasePersistableUriPermission(
        Uri.parse(uri),
        Intent.FLAG_GRANT_READ_URI_PERMISSION
      );
    } catch (Exception ignored) {}
    last = 0;
  }

  static boolean enabled(Context c, String pin, String folder) {
    SharedPreferences prefs = State.prefs(c);
    return (
      prefs.getBoolean("autoReceive", false) &&
      !pin.isEmpty() &&
      pin.equals(prefs.getString("photoPin", "")) &&
      folder.equals(prefs.getString("photoTree", "")) &&
      !folder.isEmpty()
    );
  }

  static boolean wifi(Context c) {
    ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
    NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
    return (
      caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    );
  }

  static void check(Context c, JSONObject pair) throws Exception {
    SharedPreferences prefs = State.prefs(c);
    String folder = prefs.getString("photoTree", ""),
      pin = pair.optString("pin");
    long now = android.os.SystemClock.elapsedRealtime();
    if (
      !enabled(c, pin, folder) || !wifi(c) || (last > 0 && now - last < 90000)
    ) return;
    last = now;
    Uri tree = Uri.parse(folder);
    Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(
      tree,
      DocumentsContract.getTreeDocumentId(tree)
    );
    SharedPreferences copied = c.getSharedPreferences("backedUpPhotos", 0);
    try (
      Cursor cur = c
        .getContentResolver()
        .query(
          children,
          new String[] {
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
          },
          null,
          null,
          null
        )
    ) {
      int sent = 0;
      while (cur != null && cur.moveToNext() && sent < 5) {
        if (
          !enabled(c, pin, folder) ||
          !wifi(c) ||
          TransferDialog.waiting.get() > 0
        ) return;
        String mime = cur.getString(2);
        if (
          mime == null ||
          !mime.startsWith("image/") ||
          cur.getLong(3) <= 0 ||
          cur.getLong(3) > Transfers.LIMIT ||
          cur.getLong(4) <= prefs.getLong("photoSince", Long.MAX_VALUE)
        ) continue;
        Uri uri = DocumentsContract.buildDocumentUriUsingTree(
          tree,
          cur.getString(0)
        );
        String key = pin + ":" + uri,
          version = cur.getLong(3) + ":" + cur.getLong(4);
        if (version.equals(copied.getString(key, ""))) continue;
        if (
          !pin.equals(
            new JSONObject(prefs.getString("pairing", "{}")).optString("pin")
          )
        ) return;
        File tmp = File.createTempFile("photo-", ".partial", c.getCacheDir());
        try {
          try (
            InputStream in = c.getContentResolver().openInputStream(uri);
            OutputStream out = new FileOutputStream(tmp)
          ) {
            Transfers.copy(
              in,
              out,
              "Backing up",
              cur.getString(1),
              cur.getLong(3)
            );
          }
          if (
            tmp.length() != cur.getLong(3) ||
            !enabled(c, pin, folder) ||
            !wifi(c)
          ) continue;
          Jobs.sendFile(c, tmp, cur.getString(1), uri.toString(), pin);
          copied.edit().putString(key, version).apply();
          sent++;
        } finally {
          tmp.delete();
        }
      }
    }
  }
}
