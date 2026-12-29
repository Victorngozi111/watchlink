package com.watchlink.community;

import android.content.*;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.*;
import java.net.URLEncoder;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class Jobs {

  static synchronized JSONArray all(Context c) {
    try {
      return new JSONArray(State.prefs(c).getString("transfers", "[]"));
    } catch (Exception e) {
      return new JSONArray();
    }
  }

  static synchronized void save(
    Context c,
    JSONObject row
  ) throws JSONException {
    JSONArray old = all(c),
      next = new JSONArray();
    row.put("updated", System.currentTimeMillis());
    next.put(row);
    for (int i = 0; i < old.length() && next.length() < 200; i++) if (
      !old.getJSONObject(i).getString("id").equals(row.getString("id"))
    ) next.put(old.getJSONObject(i));
    State.prefs(c).edit().putString("transfers", next.toString()).commit();
  }

  static JSONObject create(
    Context c,
    String name,
    String direction
  ) throws Exception {
    JSONObject pair = new JSONObject(State.prefs(c).getString("pairing", ""));
    return new JSONObject()
      .put("id", UUID.randomUUID().toString())
      .put("name", name)
      .put("direction", direction)
      .put("pairing", pair)
      .put("state", "preparing")
      .put("bytes", 0);
  }

  static JSONObject pair(Context c, JSONObject job) throws Exception {
    JSONObject original = job.getJSONObject("pairing"),
      active = new JSONObject(State.prefs(c).getString("pairing", "{}"));
    if (
      (!original.has("id") ||
        original.optString("id").equals(active.optString("id"))) &&
      original.optString("pin").equals(active.optString("pin"))
    ) return active;
    return original;
  }

  static void failed(Context c, JSONObject job, Exception e) {
    try {
      job.put("state", "interrupted").put("error", e.getMessage());
      save(c, job);
    } catch (Exception ignored) {}
  }

  static String sendFile(
    Context c,
    File file,
    String name,
    String source
  ) throws Exception {
    return sendFile(c, file, name, source, null);
  }

  static String sendFile(
    Context c,
    File file,
    String name,
    String source,
    String backupPin
  ) throws Exception {
    JSONObject job = create(c, name, "sent");
    if (backupPin != null) {
      if (
        !backupPin.equals(job.getJSONObject("pairing").optString("pin"))
      ) throw new IOException("Laptop changed");
      job.put("backupPin", backupPin);
    }
    File folder = new File(c.getFilesDir(), "outbox");
    if (!folder.exists() && !folder.mkdirs()) throw new IOException(
      "Cannot prepare outgoing file"
    );
    File stage = new File(folder, job.getString("id"));
    job.put("file", stage.getAbsolutePath()).put("source", source);
    save(c, job);
    try {
      if (!file.renameTo(stage)) try (
        InputStream in = new FileInputStream(file);
        OutputStream out = new FileOutputStream(stage)
      ) {
        Transfers.copy(in, out, "Preparing", name, file.length());
      }
      job.put("size", stage.length()).put("state", "queued");
      save(c, job);
      upload(c, job);
      return "Sent " + name;
    } catch (Exception e) {
      failed(c, job, e);
      throw e;
    }
  }

  static void upload(Context c, JSONObject job) throws Exception {
    File file = new File(job.getString("file"));
    if (
      !file.isFile() || file.length() != job.getLong("size")
    ) throw new IOException(
      "Outgoing copy unavailable; share the original again"
    );
    JSONObject pair = pair(c, job);
    long size = file.length();
    Transfers.progress("Checking", job.getString("name"), 0, size);
    String checksum = Sharing.hash(new FileInputStream(file));
    int failures = 0;
    long saved = 0;
    byte[] chunk = new byte[1024 * 1024];
    try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
      while (true) {
        Transfers.checkpoint();
        try {
          JSONObject status = Peers.post(
            c,
            pair,
            "/native/uploads",
            new JSONObject()
              .put("id", job.getString("id"))
              .put("name", job.getString("name"))
              .put("sha256", checksum)
              .put("size", size)
          );
          long offset = status.getLong("offset");
          if (offset < 0 || offset > size) throw new IOException(
            "Invalid resume offset"
          );
          if (status.optBoolean("complete")) {
            if (
              !checksum.equals(status.optString("sha256"))
            ) throw new IOException(
              "Update WatchLink on the laptop to verify files"
            );
            job.put("state", "complete").put("bytes", size);
            save(c, job);
            file.delete();
            return;
          }
          input.seek(offset);
          while (offset < size) {
            Transfers.checkpoint();
            if (
              job.has("backupPin") &&
              (!PhotoBackup.wifi(c) ||
                !PhotoBackup.enabled(
                  c,
                  job.getString("backupPin"),
                  State.prefs(c).getString("photoTree", "")
                ))
            ) throw new IOException("Photo backup paused");
            int length = (int) Math.min(1024 * 1024, size - offset);
            input.readFully(chunk, 0, length);
            HttpsURLConnection conn = Transfers.connection(
              pair,
              "/native/uploads/" + job.getString("id") + "?offset=" + offset,
              "PUT"
            );
            try {
              conn.setDoOutput(true);
              conn.setFixedLengthStreamingMode(length);
              conn.setRequestProperty(
                "Content-Type",
                "application/octet-stream"
              );
              try (OutputStream out = conn.getOutputStream()) {
                out.write(chunk, 0, length);
              }
              JSONObject reply = new JSONObject(Transfers.response(conn));
              long next = reply.getLong("offset");
              if (next != offset + length) throw new IOException(
                "Invalid chunk acknowledgement"
              );
              offset = next;
              job.put("bytes", offset).put("state", "sending");
              long now = android.os.SystemClock.elapsedRealtime();
              if (now - saved >= 1000) {
                save(c, job);
                saved = now;
              }
              Transfers.progress(
                "Sending",
                job.getString("name"),
                offset,
                size
              );
              failures = 0;
            } finally {
              conn.disconnect();
            }
          }
        } catch (Exception e) {
          if (++failures > 4) throw e;
          Transfers.checkpoint();
          Transfers.progress(
            "Reconnecting",
            job.getString("name"),
            job.optLong("bytes"),
            size
          );
          Thread.sleep(failures * 700);
          Peers.refreshAddress(c);
          pair = pair(c, job);
        }
      }
    } catch (Exception e) {
      failed(c, job, e);
      throw e;
    }
  }

  static String receive(Context c) throws Exception {
    JSONObject pair = new JSONObject(State.prefs(c).getString("pairing", ""));
    HttpsURLConnection conn = Transfers.connection(
      pair,
      "/native/inbox",
      "GET"
    );
    JSONArray inbox;
    try {
      inbox = new JSONArray(Transfers.response(conn));
    } finally {
      conn.disconnect();
    }
    int count = 0;
    for (int i = 0; i < inbox.length(); i++) {
      JSONObject item = inbox.getJSONObject(i),
        job = null;
      if (
        "paused".equals(item.optString("state")) ||
        "blocked".equals(item.optString("state"))
      ) continue;
      JSONArray history = all(c);
      for (int j = 0; j < history.length(); j++) {
        JSONObject row = history.getJSONObject(j);
        if (
          "received".equals(row.optString("direction")) &&
          item.getString("id").equals(row.optString("remoteId")) &&
          pair
            .getString("pin")
            .equals(row.getJSONObject("pairing").getString("pin"))
        ) {
          job = row;
          break;
        }
      }
      if (job == null) {
        job = create(c, item.getString("name"), "received")
          .put("remoteId", item.getString("id"))
          .put("size", item.getLong("size"))
          .put("pairing", pair);
        save(c, job);
      }
      try {
        download(c, job);
        count++;
      } catch (Exception e) {
        if (!"complete".equals(job.optString("state"))) failed(c, job, e);
        if (
          e instanceof Transfers.NoSpaceException ||
          e instanceof FileNotFoundException ||
          String.valueOf(e.getMessage()).startsWith("Source file")
        ) {
          Peers.post(
            c,
            pair,
            "/native/hold?id=" +
              URLEncoder.encode(item.getString("id"), "UTF-8"),
            new JSONObject().put("error", e.getMessage())
          );
          continue;
        }
        throw e;
      }
    }
    return "Received " + count + " file(s) in Downloads/WatchLink";
  }

  static void ack(Context c, JSONObject job) throws Exception {
    HttpsURLConnection conn = Transfers.connection(
      pair(c, job),
      "/native/ack?id=" + URLEncoder.encode(job.getString("remoteId"), "UTF-8"),
      "POST"
    );
    try {
      Transfers.response(conn);
    } finally {
      conn.disconnect();
    }
  }

  static void download(Context c, JSONObject job) throws Exception {
    if ("complete".equals(job.optString("state"))) {
      ack(c, job);
      return;
    }
    long size = job.getLong("size");
    if (size < 0 || size > Transfers.LIMIT) throw new IOException(
      "Invalid file size"
    );
    String name = job.getString("name").replaceAll("[\\\\/\\p{Cntrl}]", "_");
    String expected = Peers.post(
      c,
      pair(c, job),
      "/native/digest",
      new JSONObject().put("id", job.getString("remoteId"))
    ).getString("sha256");
    if (!expected.matches("[a-f0-9]{64}")) throw new IOException(
      "Invalid file checksum"
    );
    Uri uri = null;
    if (job.has("uri")) {
      uri = Uri.parse(job.getString("uri"));
      try (
        android.os.ParcelFileDescriptor probe = c
          .getContentResolver()
          .openFileDescriptor(uri, "r")
      ) {
        if (probe == null) throw new FileNotFoundException("Download removed");
      } catch (FileNotFoundException missing) {
        uri = null;
        job.remove("uri");
        job.put("bytes", 0);
        save(c, job);
      }
    }
    if (uri == null) {
      JSONArray history = all(c);
      for (int i = 0; i < history.length(); i++) {
        JSONObject old = history.getJSONObject(i);
        if (
          !expected.equals(old.optString("sha256")) ||
          !name.equals(old.optString("name")) ||
          !old.has("uri") ||
          !old
            .getJSONObject("pairing")
            .optString("pin")
            .equals(job.getJSONObject("pairing").optString("pin"))
        ) continue;
        Uri prior = Uri.parse(old.getString("uri"));
        boolean same = false;
        try {
          same = expected.equals(
            Sharing.hash(c.getContentResolver().openInputStream(prior))
          );
        } catch (IOException | SecurityException ignored) {}
        if (same) {
          job
            .put("uri", prior.toString())
            .put("sha256", expected)
            .put("state", "complete")
            .put("bytes", size);
          save(c, job);
          ack(c, job);
          return;
        }
      }
      Transfers.space(c, size);
      String ext = android.webkit.MimeTypeMap.getFileExtensionFromUrl(
        name.replace(" ", "_")
      );
      String mime =
        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(
          ext.toLowerCase(Locale.ROOT)
        );
      ContentValues v = new ContentValues();
      v.put(MediaStore.Downloads.DISPLAY_NAME, name);
      v.put(
        MediaStore.Downloads.MIME_TYPE,
        mime == null ? "application/octet-stream" : mime
      );
      v.put(MediaStore.Downloads.RELATIVE_PATH, "Download/WatchLink");
      v.put(MediaStore.Downloads.IS_PENDING, 1);
      uri = c
        .getContentResolver()
        .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
      if (uri == null) throw new IOException("Cannot create download");
      job.put("uri", uri.toString());
      save(c, job);
      try (
        OutputStream empty = c.getContentResolver().openOutputStream(uri, "w")
      ) {
        if (empty == null) throw new IOException("Cannot create download file");
      }
    }
    int failures = 0;
    try {
      while (true) {
        Transfers.checkpoint();
        long offset;
        try (
          android.os.ParcelFileDescriptor fd = c
            .getContentResolver()
            .openFileDescriptor(uri, "r")
        ) {
          offset = fd.getStatSize();
        }
        if (offset < 0 || offset > size) throw new IOException(
          "Invalid saved download"
        );
        Transfers.space(c, size - offset);
        if (offset == size) {
          Transfers.progress("Checking", name, 0, size);
          if (
            !expected.equals(
              Sharing.hash(c.getContentResolver().openInputStream(uri))
            )
          ) {
            c.getContentResolver().delete(uri, null, null);
            job.remove("uri");
            job.put("bytes", 0);
            save(c, job);
            throw new IOException("Copy did not match. Retry the transfer");
          }
          job.put("sha256", expected);
          ContentValues values = new ContentValues();
          values.put(MediaStore.Downloads.IS_PENDING, 0);
          c.getContentResolver().update(uri, values, null, null);
          job.put("state", "complete").put("bytes", size);
          save(c, job);
          ack(c, job);
          return;
        }
        HttpsURLConnection conn = Transfers.connection(
          pair(c, job),
          "/native/file?id=" +
            URLEncoder.encode(job.getString("remoteId"), "UTF-8"),
          "GET"
        );
        conn.setRequestProperty("Range", "bytes=" + offset + "-");
        try {
          int status = conn.getResponseCode();
          if (status == 423) {
            job.put("state", "paused");
            save(c, job);
            return;
          }
          if (status == 409 || status == 404) throw new IOException(
            "Source file changed or unavailable. Send it again from the laptop."
          );
          if (
            status != 206 && (status != 200 || offset != 0)
          ) throw new IOException("Download unavailable (" + status + ")");
          if (
            status == 206 &&
            !String.valueOf(conn.getHeaderField("Content-Range")).equals(
              "bytes " + offset + "-" + (size - 1) + "/" + size
            )
          ) throw new IOException("Invalid download range");
          try (
            InputStream in = conn.getInputStream();
            OutputStream out = c
              .getContentResolver()
              .openOutputStream(uri, "wa")
          ) {
            byte[] bytes = new byte[65536];
            int n;
            long last = 0;
            while ((n = in.read(bytes)) != -1) {
              Transfers.checkpoint();
              if (offset + n > size) throw new IOException(
                "Download exceeds declared size"
              );
              out.write(bytes, 0, n);
              offset += n;
              long now = android.os.SystemClock.elapsedRealtime();
              if (now - last > 150) {
                Transfers.progress("Receiving", name, offset, size);
                last = now;
              }
            }
          }
          job.put("bytes", offset).put("state", "receiving");
          save(c, job);
          if (offset != size) throw new IOException("Connection interrupted");
          failures = 0;
        } catch (Exception e) {
          Transfers.checkpoint();
          if (
            e instanceof Transfers.NoSpaceException ||
            String.valueOf(e.getMessage()).startsWith("Source file") ||
            ++failures > 4
          ) throw e;
          Thread.sleep(failures * 700);
          Peers.refreshAddress(c);
        } finally {
          conn.disconnect();
        }
      }
    } catch (Exception e) {
      if (!"complete".equals(job.optString("state"))) failed(c, job, e);
      throw e;
    }
  }

  static String retry(Context c, JSONObject job) throws Exception {
    synchronized (Transfers.MUTEX) {
      if ("sent".equals(job.getString("direction"))) upload(c, job);
      else download(c, job);
      return "Transfer complete";
    }
  }
}
