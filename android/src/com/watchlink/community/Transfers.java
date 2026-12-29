package com.watchlink.community;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.security.cert.*;
import java.util.*;
import javax.net.ssl.*;
import org.json.*;

final class Transfers {

  static final long LIMIT = 2L * 1024 * 1024 * 1024;
  static final Object MUTEX = new Object();

  static class Control {

    volatile boolean paused, cancelled;
    volatile HttpsURLConnection connection;

    void cancel() {
      cancelled = true;
      HttpsURLConnection c = connection;
      if (c != null) c.disconnect();
    }
  }

  static final ThreadLocal<Control> control = new ThreadLocal<>();

  static void checkpoint() throws IOException {
    Control value = control.get();
    while (value != null && value.paused && !value.cancelled)
      try {
        Thread.sleep(150);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IOException("Transfer interrupted", e);
      }
    if (
      Thread.currentThread().isInterrupted() ||
      (value != null && value.cancelled)
    ) throw new IOException("Transfer stopped");
  }

  static final class Progress {

    final String stage, name;
    final long done, total;

    Progress(String s, String n, long d, long t) {
      stage = s;
      name = n;
      done = d;
      total = t;
    }
  }

  static volatile Progress current = new Progress("Ready", "", 0, 0);
  static SSLSocketFactory cachedFactory;
  static String cachedPin;

  interface Observer {
    void update(String stage, String name, long done, long total);
  }

  static final ThreadLocal<Observer> observer = new ThreadLocal<>();

  static void observe(Observer value) {
    if (value == null) observer.remove();
    else observer.set(value);
  }

  static void progress(String stage, String name, long done, long total) {
    current = new Progress(stage, name, done, total);
    Observer o = observer.get();
    if (o != null) o.update(stage, name, done, total);
  }

  static class NoSpaceException extends IOException {

    NoSpaceException() {
      super("Not enough phone storage. Free space, then retry.");
    }
  }

  static void space(Context c, long required) throws IOException {
    if (
      required > 0 &&
      c.getFilesDir().getUsableSpace() < required + 16L * 1024 * 1024
    ) throw new NoSpaceException();
  }

  static void savePairing(Context c, String raw) throws Exception {
    JSONObject j = new JSONObject(raw);
    URL u = new URL(j.getString("url"));
    String host = u.getHost();
    boolean local =
      host.matches("10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}") ||
      host.matches("192\\.168\\.\\d{1,3}\\.\\d{1,3}") ||
      host.matches("172\\.(1[6-9]|2\\d|3[01])\\.\\d{1,3}\\.\\d{1,3}");
    if (
      !"https".equals(u.getProtocol()) ||
      !local ||
      u.getUserInfo() != null ||
      !u.getPath().isEmpty() ||
      u.getQuery() != null ||
      u.getRef() != null
    ) throw new IOException("Pairing must use a local HTTPS address.");
    if (
      !j.getString("pin").matches("[a-f0-9]{64}") ||
      !j.getString("token").matches("[a-f0-9]{64}")
    ) throw new IOException("Invalid pairing code");
    State.prefs(c).edit().putString("pairing", j.toString()).apply();
    Peers.remember(c, j);
  }

  static HttpsURLConnection connection(
    Context c,
    String route,
    String method
  ) throws Exception {
    String raw = State.prefs(c).getString("pairing", "");
    if (raw.isEmpty()) throw new IOException("Tap Connect to laptop first.");
    return connection(new JSONObject(raw), route, method);
  }

  static HttpsURLConnection connection(
    JSONObject j,
    String route,
    String method
  ) throws Exception {
    String expected = j.getString("pin");
    SSLSocketFactory factory;
    synchronized (Transfers.class) {
      if (cachedFactory == null || !expected.equals(cachedPin)) {
        X509TrustManager trust = new X509TrustManager() {
          public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
          }

          public void checkClientTrusted(
            X509Certificate[] chain,
            String auth
          ) throws CertificateException {
            throw new CertificateException("Client certificates unsupported");
          }

          public void checkServerTrusted(
            X509Certificate[] chain,
            String auth
          ) throws CertificateException {
            try {
              if (chain.length == 0) throw new CertificateException(
                "No server certificate"
              );
              byte[] hash = MessageDigest.getInstance("SHA-256").digest(
                chain[0].getEncoded()
              );
              StringBuilder hex = new StringBuilder();
              for (byte b : hash)
                hex.append(
                  String.format(java.util.Locale.ROOT, "%02x", b & 255)
                );
              if (
                !MessageDigest.isEqual(
                  expected.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                  hex
                    .toString()
                    .getBytes(java.nio.charset.StandardCharsets.US_ASCII)
                )
              ) throw new CertificateException(
                "Laptop certificate changed. Pair again."
              );
            } catch (GeneralSecurityException e) {
              throw new CertificateException(e);
            }
          }
        };
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(null, new TrustManager[] { trust }, null);
        cachedFactory = tls.getSocketFactory();
        cachedPin = expected;
      }
      factory = cachedFactory;
    }
    HttpsURLConnection conn = (HttpsURLConnection) new URL(
      j.getString("url") + route
    ).openConnection();
    conn.setSSLSocketFactory(factory);
    // Identity is checked by the exact paired certificate, not a public DNS name.
    conn.setHostnameVerifier((host, session) -> true);
    conn.setInstanceFollowRedirects(false);
    conn.setRequestProperty(
      "Authorization",
      "Bearer " + j.optString("token", "")
    );
    conn.setConnectTimeout(4500);
    conn.setReadTimeout(20000);
    conn.setRequestMethod(method);
    Control value = control.get();
    if (value != null) {
      checkpoint();
      value.connection = conn;
    }
    return conn;
  }

  static String response(HttpsURLConnection c) throws Exception {
    int status = c.getResponseCode();
    if (status != 200) {
      c.disconnect();
      throw new IOException("Laptop returned HTTP " + status);
    }
    try (
      InputStream in = c.getInputStream();
      ByteArrayOutputStream out = new ByteArrayOutputStream()
    ) {
      byte[] b = new byte[4096];
      int n;
      while ((n = in.read(b)) != -1) {
        if (out.size() + n > ("/native/clip".equals(c.getURL().getPath())?10:1) * 1024 * 1024) throw new IOException(
          "Response too large"
        );
        out.write(b, 0, n);
      }
      return out.toString("UTF-8");
    }
  }

  static String test(Context c) throws Exception {
    response(connection(c, "/native/inbox", "GET"));
    return "Laptop connected securely";
  }

  static long copy(InputStream in, OutputStream out) throws IOException {
    return copy(in, out, "Preparing", "", -1);
  }

  static long copy(
    InputStream in,
    OutputStream out,
    String stage,
    String name,
    long expected
  ) throws IOException {
    if (in == null || out == null) throw new IOException(
      "File could not be opened"
    );
    byte[] bytes = new byte[65536];
    long total = 0,
      last = 0;
    int n;
    progress(stage, name, 0, expected);
    while ((n = in.read(bytes)) != -1) {
      checkpoint();
      total += n;
      if (total > LIMIT) throw new IOException("Maximum file size is 2 GB");
      out.write(bytes, 0, n);
      long now = android.os.SystemClock.elapsedRealtime();
      if (now - last >= 120) {
        progress(stage, name, total, expected);
        last = now;
      }
    }
    progress(stage, name, total, expected);
    return total;
  }

  static void upload(Context c, File file, String name) throws Exception {
    Jobs.sendFile(c, file, name, "");
  }

  static String send(Context c, List<Uri> uris, String text) throws Exception {
    synchronized (MUTEX) {
      int count = 0;
      for (Uri uri : uris) {
        if (!"content".equals(uri.getScheme())) throw new IOException(
          "Only Android shared content is accepted."
        );
        String name = "shared-file";
        long size = -1;
        try (
          Cursor cursor = c
            .getContentResolver()
            .query(
              uri,
              new String[] {
                OpenableColumns.DISPLAY_NAME,
                OpenableColumns.SIZE,
              },
              null,
              null,
              null
            )
        ) {
          if (cursor != null && cursor.moveToFirst()) {
            if (!cursor.isNull(0)) name = cursor.getString(0);
            if (!cursor.isNull(1)) size = cursor.getLong(1);
          }
        }
        if (size > LIMIT) throw new IOException("Maximum file size is 2 GB");
        space(c, size);
        File temp = File.createTempFile("share-", ".partial", c.getCacheDir());
        try {
          try (
            InputStream in = c.getContentResolver().openInputStream(uri);
            OutputStream out = new FileOutputStream(temp)
          ) {
            copy(in, out, "Preparing", name, -1);
          }
          Jobs.sendFile(c, temp, name, uri.toString());
          count++;
        } finally {
          temp.delete();
        }
      }
      if (text != null && !text.isEmpty()) {
        File temp = File.createTempFile("text-", ".txt", c.getCacheDir());
        try {
          try (OutputStream out = new FileOutputStream(temp)) {
            out.write(text.getBytes("UTF-8"));
          }
          upload(c, temp, "Shared text.txt");
          count++;
        } finally {
          temp.delete();
        }
      }
      return (
        "Sent " + count + " item(s). On your laptop, choose Open received files."
      );
    }
  }

  static String receive(Context c) throws Exception {
    synchronized (MUTEX) {
      return Jobs.receive(c);
    }
  }
}
