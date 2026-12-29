package com.watchlink.community;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** One held network request while idle; file work never runs on the UI/audio thread. */
public final class LinkService extends Service {

  static volatile LinkService instance;
  static volatile boolean connected;
  volatile boolean stopped;
  volatile HttpsURLConnection waiting;
  volatile Transfers.Control receiving;
  Thread worker;
  long lastNotice;
  final Object retrySignal = new Object();
  long generation;
  ConnectivityManager networks;
  ConnectivityManager.NetworkCallback networkCallback;

  static void reconnect() {
    LinkService service = instance;
    if (service != null) service.wakeConnection();
  }

  void wakeConnection() {
    synchronized (retrySignal) {
      generation++;
      connected = false;
      retrySignal.notifyAll();
    }
    HttpsURLConnection conn = waiting;
    if (conn != null && receiving == null) conn.disconnect();
  }

  static void ensure(Context c) {
    if (
      State.prefs(c).getString("pairing", "").isEmpty() ||
      !State.prefs(c).getBoolean("autoReceive", false)
    ) return;
    if (instance == null) try {
      c.startForegroundService(new Intent(c, LinkService.class));
    } catch (Exception e) {
      State.message(c, "Open WatchLink to reconnect files");
    }
  }

  public void onCreate() {
    super.onCreate();
    instance = this;
    NotificationChannel channel = new NotificationChannel(
      "watchlink-files",
      "WatchLink files",
      NotificationManager.IMPORTANCE_LOW
    );
    channel.setDescription("File connection to your paired laptop");
    channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
    getSystemService(NotificationManager.class).createNotificationChannel(
      channel
    );
    startForeground(42, notice("Connecting to laptop", 0, -1));
    connected = false;
    try {
      networks = getSystemService(ConnectivityManager.class);
      networkCallback = new ConnectivityManager.NetworkCallback() {
        public void onAvailable(Network network) {
          if (!connected) wakeConnection();
        }

        public void onLost(Network network) {
          wakeConnection();
        }

        public void onLinkPropertiesChanged(
          Network network,
          LinkProperties properties
        ) {
          if (!connected) wakeConnection();
        }
      };
      networks.registerNetworkCallback(
        new NetworkRequest.Builder()
          .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
          .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
          .build(),
        networkCallback
      );
    } catch (Exception ignored) {}
    worker = new Thread(this::run, "WatchLink incoming files");
    worker.start();
  }

  public int onStartCommand(Intent intent, int flags, int id) {
    return START_NOT_STICKY;
  }

  Notification notice(String text, long done, long total) {
    Intent open = new Intent(this, MainActivity.class).putExtra(
      "open_tools",
      true
    );
    Notification.Builder b = new Notification.Builder(this, "watchlink-files")
      .setSmallIcon(com.watchlink.community.R.drawable.torch)
      .setContentTitle("WatchLink")
      .setContentText(text)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setVisibility(Notification.VISIBILITY_PRIVATE)
      .setContentIntent(
        PendingIntent.getActivity(
          this,
          42,
          open,
          PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        )
      );
    if (total >= 0) b.setProgress(
      1000,
      total == 0 ? 1000 : (int) Math.min(1000, (done * 1000) / total),
      false
    );
    return b.build();
  }

  void update(String text, long done, long total, boolean force) {
    long now = SystemClock.elapsedRealtime();
    if (force || now - lastNotice >= 750) {
      lastNotice = now;
      getSystemService(NotificationManager.class).notify(
        42,
        notice(text, done, total)
      );
    }
  }

  void run() {
    android.os.Process.setThreadPriority(
      android.os.Process.THREAD_PRIORITY_BACKGROUND
    );
    long revision = 0,
      seenGeneration = -1;
    int failures = 0;
    while (!stopped && State.prefs(this).getBoolean("autoReceive", false))
      try {
        synchronized (retrySignal) {
          if (seenGeneration != generation) {
            seenGeneration = generation;
            revision = 0;
            failures = 0;
          }
        }
        if (revision == 0 && Peers.reportNow(this)) {
          synchronized (retrySignal) {
            if (seenGeneration != generation) continue;
            connected = true;
          }
          update("Connected - files arrive automatically", 0, -1, true);
        }
        JSONObject pairing = new JSONObject(
          State.prefs(this).getString("pairing", "")
        );
        HttpsURLConnection conn = Transfers.connection(
          pairing,
          "/native/events?after=" + revision,
          "GET"
        );
        waiting = conn;
        conn.setReadTimeout(32000);
        JSONObject event;
        try {
          event = new JSONObject(Transfers.response(conn));
        } finally {
          conn.disconnect();
          waiting = null;
        }
        synchronized (retrySignal) {
          if (seenGeneration != generation) continue;
          connected = true;
        }
        revision = event.getLong("revision");
        failures = 0;
        if (
          event.optInt("count") > 0 || State.prefs(this).contains("photoTree")
        ) {
          if (stopped) break;
          while (
            TransferDialog.waiting.get() > 0 ||
            !TransferDialog.busy.compareAndSet(false, true)
          ) {
            if (stopped) return;
            Thread.sleep(400);
          }
          Transfers.Control control = new Transfers.Control();
          if (stopped) control.cancel();
          receiving = control;
          TransferDialog.active = control;
          Transfers.control.set(control);
          PowerManager.WakeLock wake = getSystemService(
            PowerManager.class
          ).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WatchLink:Files");
          try {
            wake.acquire(15 * 60 * 1000L);
            Transfers.observe((stage, name, done, total) ->
              update(stage + " · " + name, done, total, false)
            );
            synchronized (Transfers.MUTEX) {
              Transfers.checkpoint();
              if (event.optInt("count") > 0) Jobs.receive(this);
              try {
                PhotoBackup.check(this, pairing);
              } catch (Exception problem) {
                update(
                  "Photo backup paused. Check the folder and storage",
                  0,
                  -1,
                  true
                );
              }
            }
            Transfers.progress("Complete", "Downloads/WatchLink", 1, 1);
          } finally {
            Transfers.observe(null);
            Transfers.control.remove();
            receiving = null;
            TransferDialog.active = null;
            TransferDialog.busy.set(false);
            if (wake.isHeld()) wake.release();
          }
        }
        update("Connected · files arrive automatically", 0, -1, true);
      } catch (Exception error) {
        if (stopped) break;
        connected = false;
        Transfers.progress(
          "Waiting",
          String.valueOf(error.getMessage()),
          0,
          -1
        );
        update("Waiting for hotspot or laptop - reconnecting", 0, -1, true);
        try {
          synchronized (retrySignal) {
            if (seenGeneration == generation && !stopped) retrySignal.wait(
              ReconnectPolicy.delay(failures++)
            );
          }
          if (stopped) break;
          Peers.refreshAddress(this);
          revision = 0;
        } catch (InterruptedException end) {
          break;
        }
      }
    if (!stopped) stopSelf();
  }

  public void onDestroy() {
    stopped = true;
    connected = false;
    synchronized (retrySignal) {
      retrySignal.notifyAll();
    }
    if (networks != null && networkCallback != null) try {
      networks.unregisterNetworkCallback(networkCallback);
    } catch (Exception ignored) {}
    HttpsURLConnection conn = waiting;
    if (conn != null) conn.disconnect();
    Transfers.Control control = receiving;
    if (control != null) control.cancel();
    if (worker != null) worker.interrupt();
    instance = null;
    super.onDestroy();
  }

  public IBinder onBind(Intent intent) {
    return null;
  }
}
