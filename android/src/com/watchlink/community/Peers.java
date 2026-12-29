package com.watchlink.community;

import android.content.*;
import android.os.Build;
import android.provider.Settings;
import java.io.*;
import java.net.*;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class Peers {

  static String phoneId(Context c) {
    String id = State.prefs(c).getString("phoneId", null);
    if (id == null) {
      id = UUID.randomUUID().toString();
      State.prefs(c).edit().putString("phoneId", id).apply();
    }
    return id;
  }

  static JSONArray saved(Context c) {
    try {
      return new JSONArray(State.prefs(c).getString("laptops", "[]"));
    } catch (Exception e) {
      return new JSONArray();
    }
  }

  static synchronized void remember(
    Context c,
    JSONObject peer
  ) throws JSONException {
    if (!peer.has("id")) return;
    JSONArray old = saved(c),
      next = new JSONArray();
    for (int i = 0; i < old.length(); i++) if (
      !old.getJSONObject(i).optString("id").equals(peer.getString("id"))
    ) next.put(old.getJSONObject(i));
    next.put(peer);
    State.prefs(c).edit().putString("laptops", next.toString()).apply();
  }

  static JSONObject metadata(Context c) throws JSONException {
    return new JSONObject()
      .put("id", phoneId(c))
      .put("name", State.prefs(c).getString("displayName", Build.MODEL))
      .put("sdk", Build.VERSION.SDK_INT)
      .put("capabilities", new JSONObject().put("files", true));
  }

  static JSONObject post(
    Context c,
    JSONObject pair,
    String route,
    JSONObject body
  ) throws Exception {
    HttpsURLConnection conn =
      pair == null
        ? Transfers.connection(c, route, "POST")
        : Transfers.connection(pair, route, "POST");
    try {
      if ("/native/screen-request".equals(route)) {conn.setConnectTimeout(4000);conn.setReadTimeout(75000);}
      if ("/native/laptop-session".equals(route)) {
        conn.setConnectTimeout(3000);
        conn.setReadTimeout("start".equals(body.optString("action"))?65000:4000);
      }
        if ("/native/pair".equals(route)) {
        conn.setReadTimeout(60000);
      }
      if (
        "/native/digest".equals(route) || "/native/uploads".equals(route)
      ) conn.setReadTimeout(180000);
      if ("/native/clip".equals(route)||"/native/hello".equals(route)) {
        conn.setConnectTimeout(2500);
        conn.setReadTimeout(3500);
      }
      byte[] data = body.toString().getBytes("UTF-8");
      conn.setDoOutput(true);
      conn.setFixedLengthStreamingMode(data.length);
      conn.setRequestProperty("Content-Type", "application/json");
      try (OutputStream out = conn.getOutputStream()) {
        out.write(data);
      }
      return new JSONObject(Transfers.response(conn));
    } finally {
      conn.disconnect();
    }
  }

  static final java.util.concurrent.atomic.AtomicBoolean pending =
    new java.util.concurrent.atomic.AtomicBoolean();
  static final java.util.concurrent.ExecutorService network =
    java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(() -> {
        android.os.Process.setThreadPriority(
          android.os.Process.THREAD_PRIORITY_BACKGROUND
        );
        r.run();
      }, "Laptop connection");
      t.setDaemon(true);
      return t;
    });

  static void refresh(Context c) {
    schedule(c, true);
  }

  static void report(Context c) {
    schedule(c, false);
  }

  static void schedule(Context context, boolean discover) {
    Context c = context.getApplicationContext();
    if (
      State.prefs(c).getString("pairing", "").isEmpty() ||
      TransferDialog.busy.get() ||
      !pending.compareAndSet(false, true)
    ) return;
    network.execute(() -> {
      try {
        synchronized (Transfers.MUTEX) {
          if (discover) refreshAddress(c);
          reportNow(c);
        }
      } finally {
        pending.set(false);
      }
    });
  }

  static boolean reportNow(Context c) {
    try {
      synchronized (Transfers.MUTEX) {
        JSONObject current = new JSONObject(
          State.prefs(c).getString("pairing", "")
        );
        JSONObject reply = post(c, current, "/native/hello", metadata(c));
        current
          .put("id", reply.getString("id"))
          .put("name", reply.getString("name"))
          .put("token", reply.getString("token"));
        Transfers.savePairing(c, current.toString());
      }
      return true;
    } catch (Exception ignored) {
      return false;
    }
  }

  static List<JSONObject> discover(Context c) throws Exception {
    ArrayList<JSONObject> result = new ArrayList<>();
    HashSet<String> addresses = new HashSet<>();
    addresses.add("255.255.255.255");
    Enumeration<NetworkInterface> interfaces =
      NetworkInterface.getNetworkInterfaces();
    while (interfaces.hasMoreElements()) {
      NetworkInterface n = interfaces.nextElement();
      if (!n.isUp() || n.isLoopback()) continue;
      for (InterfaceAddress a : n.getInterfaceAddresses())
        if (a.getBroadcast() != null) addresses.add(
          a.getBroadcast().getHostAddress()
        );
    }
    if (c != null) {
      JSONArray known = saved(c);
      for (int i = 0; i < known.length(); i++) try {
        String host = new URL(
          known.getJSONObject(i).getString("url")
        ).getHost();
        if (
          host.matches("(?:10|192\\.168|172\\.(?:1[6-9]|2\\d|3[01]))\\.[0-9.]+")
        ) addresses.add(host);
      } catch (Exception ignored) {}
    }
    try (DatagramSocket socket = new DatagramSocket()) {
      socket.setBroadcast(true);
      socket.setSoTimeout(250);
      byte[] query = "WATCHLINK_DISCOVER_V1".getBytes("UTF-8");
      for (String address : addresses)
        try {
          socket.send(
            new DatagramPacket(
              query,
              query.length,
              InetAddress.getByName(address),
              21377
            )
          );
        } catch (Exception ignored) {}
      long end = System.currentTimeMillis() + 1800;
      HashSet<String> ids = new HashSet<>();
      while (System.currentTimeMillis() < end) {
        try {
          byte[] bytes = new byte[4096];
          DatagramPacket packet = new DatagramPacket(bytes, bytes.length);
          socket.receive(packet);
          JSONObject peer = new JSONObject(
            new String(bytes, 0, packet.getLength(), "UTF-8")
          );
          int port = peer.optInt("port");
          if (
            !"WATCHLINK_DISCOVER_V1".equals(peer.optString("protocol")) ||
            !peer.optString("pin").matches("[a-f0-9]{64}") ||
            port < 1 ||
            port > 65535 ||
            !ids.add(peer.getString("id"))
          ) continue;
          peer.put(
            "url",
            "https://" + packet.getAddress().getHostAddress() + ":" + port
          );
          result.add(peer);
        } catch (SocketTimeoutException | JSONException ignored) {}
      }
    }
    return result;
  }

  static void refreshAddress(Context c) {
    try {
      String raw = State.prefs(c).getString("pairing", "");
      if (raw.isEmpty()) return;
      JSONObject current = new JSONObject(raw);
      for (JSONObject found : discover(c))
        if (
          ReconnectPolicy.sameLaptop(
            current.optString("id"),
            current.optString("pin"),
            found.optString("id"),
            found.optString("pin")
          )
        ) {
          synchronized (Transfers.MUTEX) {
            JSONObject latest = new JSONObject(
              State.prefs(c).getString("pairing", "")
            );
            if (
              !ReconnectPolicy.sameLaptop(
                current.optString("id"),
                current.optString("pin"),
                latest.optString("id"),
                latest.optString("pin")
              )
            ) return;
            latest.put("url", found.getString("url"));
            Transfers.savePairing(c, latest.toString());
          }
          return;
        }
    } catch (Exception ignored) {}
  }
}
