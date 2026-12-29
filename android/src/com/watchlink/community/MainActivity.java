package com.watchlink.community;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.speech.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends PanelActivity {

  interface Job {
    String run() throws Exception;
  }

  boolean unlocked, picking;
  SpeechRecognizer speech;
  TextView connection;

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    screen = new LockScreen(this);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    lock();
  }

  LockScreen screen;

  public boolean dispatchTouchEvent(MotionEvent e) {
    if (screen != null && screen.track(e)) {
      MotionEvent cancel = MotionEvent.obtain(e);
      cancel.setAction(MotionEvent.ACTION_CANCEL);
      super.dispatchTouchEvent(cancel);
      cancel.recycle();
      screen.done.run();
      return true;
    }
    return super.dispatchTouchEvent(e);
  }

  void lock() {
    unlocked = false;
    connection = null;
    if (State.prefs(this).contains("openingType")) screen.show();
    else passwordPage();
  }

  void passwordPage() {
    screen.clear();
    boolean first = !State.prefs(this).contains("toolsPassword");
    page("WatchLink");
    text(
      first
        ? "Any character works. Short passwords are easy to guess."
        : "Enter your password"
    );
    EditText pass = field("Password", true);
    EditText confirm = first ? field("Repeat password", true) : null;
    Button go = Ui.button(
      this,
      first ? "Create password" : "Unlock",
      true,
      () -> {}
    );
    panel.addView(go, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
    go.setOnClickListener(v -> {
      String value = pass.getText().toString();
      if (
        first &&
        (value.isEmpty() || !value.equals(confirm.getText().toString()))
      ) {
        pass.setError("Enter the same nonempty password twice");
        return;
      }
      go.setEnabled(false);
      new Thread(() -> {
        boolean ok = first
          ? saveFirst(value)
          : Passwords.matches(this, "toolsPassword", value);
        runOnUiThread(() -> {
          if (
            isDestroyed() || isFinishing() || !go.isAttachedToWindow()
          ) return;
          pass.setText("");
          if (first) confirm.setText("");
          if (ok) {
            unlocked = true;
            if (!State.prefs(this).contains("openingType")) screen.edit();
            else home();
          } else {
            pass.setError(
              first ? "Could not save the password" : "Incorrect password"
            );
            go.postDelayed(() -> go.setEnabled(true), 1500);
          }
        });
      }).start();
    });
    text("Your files stay on your devices");
  }

  synchronized boolean saveFirst(String value) {
    try {
      return (
        !State.prefs(this).contains("toolsPassword") &&
        State.prefs(this)
          .edit()
          .putString("toolsPassword", Passwords.encode(value))
          .commit()
      );
    } catch (Exception e) {
      return false;
    }
  }

  EditText field(String hint, boolean password) {
    EditText f = new EditText(this);
    f.setSingleLine(true);
    f.setSaveEnabled(false);
    f.setHint(hint);
    f.setTextColor(Ui.TEXT);
    f.setHintTextColor(Ui.MUTED);
    if (password) Passwords.mask(f);
    int p = Ui.dp(this, 16);
    f.setPadding(p, p, p, p);
    f.setBackground(Ui.surface(this, Ui.CARD, 16));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.bottomMargin = Ui.dp(this, 12);
    panel.addView(f, lp);
    return f;
  }

  void home() {
    screen.clear();
    page("WatchLink");
    connection = Ui.text(this, "", 14, Ui.GOLD);
    panel.addView(connection);
    update();
    text("Use the same Wi-Fi or hotspot on both devices.");
    action("Connect to laptop", () -> openPanel(DevicesActivity.class));
    LinearLayout row = new LinearLayout(this);
    panel.addView(row);
    row.addView(
      Ui.tile(this, "01", "Send", "Choose files", true, this::pick),
      new LinearLayout.LayoutParams(0, -1, 1)
    );
    LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, -1, 1);
    right.leftMargin = Ui.dp(this, 10);
    row.addView(
      Ui.tile(this, "02", "Receive", "Check inbox", false, this::receive),
      right
    );
    action("Send a folder as ZIP", () -> pickFolder(21));
    text("Text");
    action("Send text", this::sendText);
    action("Send clipboard", this::pushClipboard);
    action("Copy from laptop", this::pullClipboard);
    text("Files");
    action("Transfer history", this::history);
    Switch auto = new Switch(this);
    auto.setText("Receive in the background");
    auto.setTextColor(Ui.TEXT);
    auto.setMinHeight(Ui.dp(this, 50));
    auto.setChecked(State.prefs(this).getBoolean("autoReceive", false));
    auto.setOnCheckedChangeListener((v, on) -> {
      State.prefs(this).edit().putBoolean("autoReceive", on).apply();
      if (on) {
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(
          new String[] { "android.permission.POST_NOTIFICATIONS" },
          4
        );
        LinkService.ensure(this);
      } else {
        PhotoBackup.stop(this);
        stopService(new Intent(this, LinkService.class));
        home();
      }
    });
    panel.addView(auto);
    boolean enabled = State.prefs(this).contains("photoTree");
    action(enabled ? "Stop photo backup" : "Back up new photos", () -> {
      if (enabled) {
        PhotoBackup.stop(this);
        home();
        return;
      }
      if (State.prefs(this).getString("pairing", "").isEmpty()) {
        State.message(this, "Connect a laptop first");
        return;
      }
      pickFolder(22);
    });
    text("Commands");
    action("Speak a command", this::speak);
    EditText command = field("Type a phrase, like next song", false);
    action("Run typed command", () -> execute(command.getText().toString()));
    action("Edit commands and password", () ->
      openPanel(ActionCenterActivity.class)
    );
    action("Opening gesture and style", screen::edit);
    action("Lock WatchLink", this::lock);
    panel.setAlpha(.4f);
    panel.animate().alpha(1).setDuration(170).start();
  }

  void update() {
    if (connection != null) connection.setText(
      LinkService.connected
        ? "Connected"
        : State.prefs(this).getString("pairing", "").isEmpty()
          ? "No laptop paired"
          : "Laptop paired"
    );
  }

  protected void onResume() {
    super.onResume();
    screen.resume();
    openingPanel = false;
    if (State.requireUnlock) {
      State.requireUnlock = false;
      lock();
    }
    if (unlocked) {
      update();
      LinkService.ensure(this);
    }
  }

  protected void onStop() {
    super.onStop();
    screen.stop();
    if (
      unlocked && !picking && !openingPanel && !isChangingConfigurations()
    ) lock();
    else if (!unlocked && screen.pad == null && State.prefs(this).contains("openingType")) lock();
    screen.stop();
  }

  boolean openingPanel;

  void openPanel(Class<?> type) {
    openingPanel = true;
    startActivity(new Intent(this, type));
  }

  protected void onPause() {
    if (speech != null) {
      speech.destroy();
      speech = null;
    }
    super.onPause();
  }

  void transfer(Job job) {
    if (State.prefs(this).getString("pairing", "").isEmpty()) {
      State.message(this, "Connect to your laptop first.");
      return;
    }
    TransferDialog.start(this, job, this::update);
  }

  void history() {
    openPanel(TransferHistoryActivity.class);
  }

  void receive() {
    transfer(() -> Transfers.receive(this));
  }

  void sendText() {
    EditText note = new EditText(this);
    note.setHint("Type or paste text");
    new AlertDialog.Builder(this)
      .setTitle("Send to laptop")
      .setView(note)
      .setPositiveButton("Send", (d, w) -> {
        String s = note.getText().toString();
        if (!s.trim().isEmpty()) transfer(() ->
          Transfers.send(this, new ArrayList<Uri>(), s)
        );
      })
      .setNegativeButton("Cancel", null)
      .show();
  }

  void pick() {
    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
      .setType("*/*")
      .addCategory(Intent.CATEGORY_OPENABLE)
      .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
    picking = true;
    startActivityForResult(i, 20);
  }

  void pushClipboard() {
    ClipboardManager cm = getSystemService(ClipboardManager.class);
    ClipData clip = cm.getPrimaryClip();
    CharSequence raw =
      clip == null || clip.getItemCount() == 0
        ? null
        : clip.getItemAt(0).getText();
    if (raw == null || raw.length() == 0) {
      State.message(this, "Copy some text first");
      return;
    }
    String value = raw.toString();
    if (
      value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 32768
    ) {
      State.message(this, "Choose up to 32 KB of text");
      return;
    }
    new AlertDialog.Builder(this)
      .setTitle("Send clipboard to your paired laptop?")
      .setMessage("Available for five minutes")
      .setNegativeButton("Cancel", null)
      .setPositiveButton("Send", (d, w) ->
        transfer(() -> {
          Sharing.clip(this, "send", value);
          return "Choose Copy from phone on your laptop";
        })
      )
      .show();
  }

  void pullClipboard() {
    transfer(() -> {
      String data = Sharing.clip(this, "read", "");
      if (data.isEmpty()) return "Send clipboard from your laptop first";
      runOnUiThread(() -> {
        if (unlocked && !isFinishing() && !isDestroyed()) getSystemService(
          ClipboardManager.class
        ).setPrimaryClip(ClipData.newPlainText("WatchLink", data));
      });
      return "Copied from laptop";
    });
  }

  void pickFolder(int code) {
    picking = true;
    startActivityForResult(
      new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
        Intent.FLAG_GRANT_READ_URI_PERMISSION |
          Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
      ),
      code
    );
  }

  void backup(Uri uri) {
    try {
      org.json.JSONObject target = new org.json.JSONObject(
        State.prefs(this).getString("pairing", "")
      );
      String pin = target.getString("pin");
      new AlertDialog.Builder(this)
        .setTitle("Back up to " + target.getString("name") + "?")
        .setMessage(
          "New photos in this folder will transfer over Wi-Fi, even while locked. Background receiving will turn on."
        )
        .setNegativeButton("Cancel", null)
        .setPositiveButton("Enable", (d, w) -> {
          try {
            getContentResolver().takePersistableUriPermission(
              uri,
              Intent.FLAG_GRANT_READ_URI_PERMISSION
            );
            State.prefs(this)
              .edit()
              .putString("photoTree", uri.toString())
              .putString("photoPin", pin)
              .putLong("photoSince", System.currentTimeMillis())
              .putBoolean("autoReceive", true)
              .apply();
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(
              new String[] { "android.permission.POST_NOTIFICATIONS" },
              4
            );
            LinkService.ensure(this);
            LinkService.reconnect();
            home();
          } catch (Exception e) {
            State.message(this, "Choose a local camera folder");
          }
        })
        .show();
    } catch (Exception e) {
      State.message(this, "Connect a laptop first");
    }
  }

  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    picking = false;
    if (
      unlocked && data != null && result == RESULT_OK && data.getData() != null
    ) {
      Uri tree = data.getData();
      if (code == 21) {
        new AlertDialog.Builder(this)
          .setTitle("Send folder and subfolders?")
          .setMessage("Hidden names starting with a dot are skipped")
          .setPositiveButton("Send ZIP", (d, w) ->
            transfer(() -> Sharing.folder(this, tree))
          )
          .setNegativeButton("Cancel", null)
          .show();
        return;
      }
      if (code == 22) {
        backup(tree);
        return;
      }
    }
    if (code != 20 || !unlocked || data == null || result != RESULT_OK) return;
    ArrayList<Uri> files = new ArrayList<>();
    if (data.getClipData() != null) for (
      int i = 0;
      i < data.getClipData().getItemCount();
      i++
    ) files.add(data.getClipData().getItemAt(i).getUri());
    else if (data.getData() != null) files.add(data.getData());
    for (Uri file : files)
      try {
        getContentResolver().takePersistableUriPermission(
          file,
          Intent.FLAG_GRANT_READ_URI_PERMISSION
        );
      } catch (SecurityException ignored) {}
    transfer(() -> Transfers.send(this, files, null));
  }

  void execute(String words) {
    if (!unlocked) return;
    String id = Actions.catalog(this).index.commands.get(
      CommandIndex.clean(words)
    );
    if (id == null) {
      State.message(
        this,
        "No matching command. Check your phrases in Edit commands."
      );
      return;
    }
    switch (id) {
      case "send":
        pick();
        return;
      case "receive":
        receive();
        return;
      case "history":
        history();
        return;
      case "lock":
        lock();
        return;
    }
    if (id.startsWith("app:")) {
      Intent launch = getPackageManager().getLaunchIntentForPackage(
        id.substring(4)
      );
      if (launch != null) startActivity(launch);
      else State.message(this, "App unavailable");
      return;
    }
    AudioManager audio = getSystemService(AudioManager.class);
    if (id.startsWith("volume_")) {
      audio.adjustStreamVolume(
        AudioManager.STREAM_MUSIC,
        id.equals("volume_up") ? 1 : -1,
        AudioManager.FLAG_SHOW_UI
      );
      return;
    }
    int key = id.equals("play")
      ? KeyEvent.KEYCODE_MEDIA_PLAY
      : id.equals("pause")
        ? KeyEvent.KEYCODE_MEDIA_PAUSE
        : id.equals("next")
          ? KeyEvent.KEYCODE_MEDIA_NEXT
          : KeyEvent.KEYCODE_MEDIA_PREVIOUS;
    audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
    audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
  }

  public void onRequestPermissionsResult(
    int code,
    String[] permissions,
    int[] result
  ) {
    super.onRequestPermissionsResult(code, permissions, result);
    if (code == 81 && result.length > 0 && result[0] == 0) screen.toggle();
    if (
      code == 3 &&
      result.length > 0 &&
      result[0] == PackageManager.PERMISSION_GRANTED &&
      unlocked
    ) speak();
  }

  void speak() {
    if (
      Build.VERSION.SDK_INT < 31 ||
      !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
    ) {
      State.message(
        this,
        "Offline speech is unavailable. Type a command instead."
      );
      return;
    }
    if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0) {
      requestPermissions(new String[] { "android.permission.RECORD_AUDIO" }, 3);
      return;
    }
    if (speech != null) speech.destroy();
    speech = SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
    speech.setRecognitionListener(
      new RecognitionListener() {
        public void onReadyForSpeech(Bundle b) {
          State.message(MainActivity.this, "Listening for one command");
        }

        public void onResults(Bundle b) {
          ArrayList<String> matches = b.getStringArrayList(
            SpeechRecognizer.RESULTS_RECOGNITION
          );
          if (matches != null && !matches.isEmpty()) execute(matches.get(0));
        }

        public void onError(int code) {
          State.message(MainActivity.this, "Try again or type a command.");
        }

        public void onBeginningOfSpeech() {}

        public void onEndOfSpeech() {}

        public void onRmsChanged(float f) {}

        public void onBufferReceived(byte[] b) {}

        public void onPartialResults(Bundle b) {}

        public void onEvent(int i, Bundle b) {}
      }
    );
    speech.startListening(
      new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(
          RecognizerIntent.EXTRA_LANGUAGE_MODEL,
          RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
        )
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
    );
  }
}
