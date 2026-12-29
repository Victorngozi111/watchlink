package com.watchlink.community;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.*;
import android.widget.*;
import java.util.*;
import org.json.*;

public class DevicesActivity extends PanelActivity {

  boolean scanning, connecting, visible;
  final Handler handler = new Handler(Looper.getMainLooper());
  final List<JSONObject> nearby = new ArrayList<>();
  TextView connection, searchStatus;
  long lastScan;
  AlertDialog pairingDialog;
  Scanner scanner;

  void scanCode() {
    if (checkSelfPermission(android.Manifest.permission.CAMERA) != 0) {
      requestPermissions(
        new String[] { android.Manifest.permission.CAMERA },
        71
      );
      return;
    }
    scanner = new Scanner(this);
  }

  public void onRequestPermissionsResult(
    int code,
    String[] names,
    int[] results
  ) {
    super.onRequestPermissionsResult(code, names, results);
    if (
      code == 71 && results.length > 0 && results[0] == 0 && alive()
    ) scanCode();
  }

  void scanned(String[] fields) {
    for (JSONObject laptop : nearby) {
      if (fields[1].equals(laptop.optString("pin"))) {
        choose(laptop, fields[2]);
        return;
      }
    }
    State.message(this, "Laptop not found yet. Check Wi-Fi and scan again");
    scan();
  }

  final Runnable tick = new Runnable() {
    public void run() {
      if (!visible) return;
      updateStatus();
      if (
        !scanning &&
        !connecting &&
        (pairingDialog == null || !pairingDialog.isShowing()) &&
        SystemClock.elapsedRealtime() - lastScan >= 10000
      ) scan();
      handler.postDelayed(this, 1000);
    }
  };

  public void onCreate(Bundle b) {
    super.onCreate(b);
    draw();
  }

  protected void onResume() {
    super.onResume();
    visible = true;
    LinkService.ensure(this);
    handler.post(tick);
    scan();
  }

  protected void onPause() {
    if (scanner != null) scanner.dialog.dismiss();
    visible = false;
    handler.removeCallbacks(tick);
    super.onPause();
  }

  boolean alive() {
    return !isFinishing() && !isDestroyed();
  }

  String selected() {
    try {
      return new JSONObject(
        State.prefs(this).getString("pairing", "")
      ).optString("id");
    } catch (Exception e) {
      return "";
    }
  }

  void draw() {
    page("Connect to laptop");
    connection = Ui.text(this, "", 19, Ui.GOLD);
    panel.addView(connection);
    updateStatus();
    text("Join the same Wi-Fi or hotspot");
    action("Scan laptop QR code", this::scanCode);
    if (!selected().isEmpty()) action("Reconnect now", () -> {
      LinkService.ensure(this);
      LinkService.reconnect();
      Peers.refresh(this);
      updateStatus();
    });
    if (!selected().isEmpty()) action("Forget this laptop", this::forget);
    JSONArray saved = Peers.saved(this);
    if (saved.length() > 0) text("Your laptops");
    Set<String> known = new HashSet<>();
    for (int i = 0; i < saved.length(); i++) try {
      JSONObject peer = saved.getJSONObject(i);
      known.add(peer.optString("id"));
      action(
        peer.optString("name", "Laptop") +
          (selected().equals(peer.optString("id")) ? " (selected)" : ""),
        () -> activate(peer)
      );
    } catch (Exception ignored) {}
    text("Nearby laptops");
    int count = 0;
    for (JSONObject peer : nearby)
      if (!known.contains(peer.optString("id"))) {
        count++;
        action("Connect to " + peer.optString("name", "Laptop"), () ->
          choose(peer)
        );
      }
    searchStatus = Ui.text(
      this,
      scanning
        ? "Searching..."
        : count > 0
          ? "Choose your laptop above"
          : "Open WatchLink on your laptop",
      14,
      Ui.MUTED
    );
    panel.addView(searchStatus);
    action(scanning ? "Searching..." : "Search again", this::scan);
    action("Done", this::finish);
  }

  void updateStatus() {
    if (connection == null) return;
    String name = "your laptop";
    try {
      name = new JSONObject(
        State.prefs(this).getString("pairing", "")
      ).optString("name", name);
    } catch (Exception ignored) {}
    connection.setText(
      connecting
        ? "Connecting..."
        : selected().isEmpty()
          ? "Let's connect"
          : LinkService.connected
            ? "Connected to " + name
            : !State.prefs(this).getBoolean("autoReceive", false)
              ? name + " is paired"
              : "Waiting for " + name
    );
  }

  void scan() {
    if (scanning || !alive()) return;
    scanning = true;
    lastScan = SystemClock.elapsedRealtime();
    if (searchStatus != null) searchStatus.setText("Searching...");
    new Thread(() -> {
      try {
        List<JSONObject> found = Peers.discover(getApplicationContext());
        runOnUiThread(() -> {
          if (!alive()) return;
          scanning = false;
          nearby.clear();
          nearby.addAll(found);
          if (
            !connecting && (pairingDialog == null || !pairingDialog.isShowing())
          ) draw();
        });
      } catch (Exception e) {
        runOnUiThread(() -> {
          scanning = false;
          if (alive() && searchStatus != null) searchStatus.setText(
            "Search will retry automatically. Check Wi-Fi or hotspot."
          );
        });
      }
    }, "Find laptops").start();
  }

  void activate(JSONObject peer) {
    if (connecting) return;
    connecting = true;
    updateStatus();
    new Thread(() -> {
      try {
        synchronized (Transfers.MUTEX) {
          Transfers.savePairing(this, peer.toString());
        }
        LinkService.reconnect();
        Peers.refreshAddress(this);
        boolean online = Peers.reportNow(this);
        runOnUiThread(() -> {
          if (!alive()) return;
          connecting = false;
          LinkService.ensure(this);
          if (online) LinkService.connected = true;
          draw();
        });
      } catch (Exception e) {
        runOnUiThread(() -> {
          if (!alive()) return;
          connecting = false;
          draw();
          State.message(
            this,
            "Couldn't connect. Check the hotspot and try again."
          );
        });
      }
    }, "Select laptop").start();
  }

  void forget() {
    String id = selected();
    new AlertDialog.Builder(this)
      .setTitle("Forget this laptop?")
      .setMessage("You’ll need a new code to reconnect.")
      .setNegativeButton("Cancel", null)
      .setPositiveButton("Forget", (d, w) -> {
        if (TransferDialog.busy.get()) {
          State.message(this, "Finish the transfer first.");
          return;
        }
        PhotoBackup.stop(this);
        stopService(new Intent(this, LinkService.class));
        JSONArray saved = Peers.saved(this),
          next = new JSONArray();
        for (int i = 0; i < saved.length(); i++) if (
          !id.equals(saved.optJSONObject(i).optString("id"))
        ) next.put(saved.optJSONObject(i));
        State.prefs(this)
          .edit()
          .remove("pairing")
          .putString("laptops", next.toString())
          .apply();
        draw();
      })
      .show();
  }

  void choose(JSONObject found) {
    choose(found, "");
  }

  void choose(JSONObject found, String scannedCode) {
    if (connecting) return;
    JSONArray known = Peers.saved(this);
    for (int i = 0; i < known.length(); i++) try {
      JSONObject old = known.getJSONObject(i);
      if (
        ReconnectPolicy.sameLaptop(
          old.optString("id"),
          old.optString("pin"),
          found.optString("id"),
          found.optString("pin")
        )
      ) {
        old.put("url", found.getString("url"));
        activate(old);
        return;
      }
    } catch (Exception ignored) {}
    EditText code = new EditText(this);
    code.setText(scannedCode);
    code.setSingleLine(true);
    code.setHint("6-digit code on laptop");
    code.setInputType(2);
    code.setFilters(new android.text.InputFilter[] {
      new android.text.InputFilter.LengthFilter(6),
    });
    AlertDialog dialog = new AlertDialog.Builder(this)
      .setTitle("Connect to " + found.optString("name", "laptop"))
      .setMessage(
        "Check that your laptop shows ID " +
          found.optString("pin").substring(0, 10) +
          (scannedCode.isEmpty()
            ? ". Enter its code."
            : ". Tap Connect to confirm.")
      )
      .setView(code)
      .setPositiveButton("Connect", null)
      .setNegativeButton("Cancel", null)
      .create();
    pairingDialog = dialog;
    dialog.setOnShowListener(d ->
      dialog.getButton(-1).setOnClickListener(v -> {
        String digits = code.getText().toString().trim();
        if (!digits.matches("[0-9]{6}")) {
          code.setError("Enter the 6-digit code");
          return;
        }
        dialog.getButton(-1).setEnabled(false);
        dialog.getButton(-1).setText("Approve on laptop...");
        code.setEnabled(false);
        dialog.getButton(-2).setEnabled(false);
        dialog.setCancelable(false);
        connecting = true;
        updateStatus();
        new Thread(() -> {
          try {
            JSONObject reply = Peers.post(
              this,
              found,
              "/native/pair",
              Peers.metadata(this).put("code", digits)
            );
            JSONObject paired = new JSONObject(found.toString());
            paired.put("token", reply.getString("token"));
            synchronized (Transfers.MUTEX) {
              Transfers.savePairing(this, paired.toString());
            }
            Peers.report(this);
            runOnUiThread(() -> {
              if (!alive()) return;
              connecting = false;
              dialog.dismiss();
              LinkService.ensure(this);
              LinkService.reconnect();
              draw();
            });
          } catch (Exception e) {
            runOnUiThread(() -> {
              if (!alive() || !dialog.isShowing()) return;
              connecting = false;
              updateStatus();
              code.setEnabled(true);
              code.setError(
                "Check the laptop code and connection, then try again."
              );
              dialog.getButton(-1).setEnabled(true);
              dialog.getButton(-1).setText("Try again");
              dialog.getButton(-2).setEnabled(true);
              dialog.setCancelable(true);
            });
          }
        }, "Pair laptop").start();
      })
    );
    dialog.show();
  }
}
