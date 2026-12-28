package com.watchlink.community;

import android.app.*;
import android.os.*;
import android.widget.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class TransferDialog {

  static volatile Transfers.Control active;
  static final AtomicBoolean busy = new AtomicBoolean();
  static final java.util.concurrent.atomic.AtomicInteger waiting =
    new java.util.concurrent.atomic.AtomicInteger();

  static void start(
    Activity activity,
    MainActivity.Job job,
    Runnable completed
  ) {
    waiting.incrementAndGet();
    Handler ui = new Handler(Looper.getMainLooper());
    LinearLayout panel = new LinearLayout(activity);
    panel.setOrientation(1);
    int p = Ui.dp(activity, 22);
    panel.setPadding(p, p, p, p);
    TextView detail = Ui.text(activity, "Connecting…", 15, Ui.TEXT),
      amount = Ui.text(activity, "", 13, Ui.MUTED);
    ProgressBar bar = new ProgressBar(
      activity,
      null,
      android.R.attr.progressBarStyleHorizontal
    );
    bar.setMax(1000);
    bar.setIndeterminate(true);
    panel.addView(detail);
    panel.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 32)));
    panel.addView(amount);
    Transfers.Control control = new Transfers.Control();
    AlertDialog dialog = new AlertDialog.Builder(activity)
      .setTitle("Transfer")
      .setView(panel)
      .setPositiveButton("Pause", null)
      .setNegativeButton("Hide", null)
      .setCancelable(false)
      .create();
    dialog.show();
    dialog.getButton(-1).setOnClickListener(v -> {
      control.paused = !control.paused;
      dialog.getButton(-1).setText(control.paused ? "Resume" : "Pause");
    });
    new Thread(() -> {
      boolean acquired = false;
      try {
        while (!busy.compareAndSet(false, true)) Thread.sleep(250);
        acquired = true;
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      } finally {
        waiting.decrementAndGet();
      }
      if (!acquired) return;
      active = control;
      Transfers.control.set(control);
      Transfers.observe((stage, name, done, total) -> {
        LinkService service = LinkService.instance;
        if (service != null) service.update(
          stage + " / " + name,
          done,
          total,
          false
        );
        ui.post(() -> {
          if (activity.isDestroyed()) return;
          detail.setText(stage + "\n" + name);
          bar.setIndeterminate(total < 0);
          if (total >= 0) bar.setProgress(
            total == 0 ? 1000 : (int) Math.min(1000, (done * 1000) / total)
          );
          amount.setText(
            total < 0
              ? bytes(done)
              : (total == 0 ? 100 : (done * 100) / total) +
                  "% · " +
                  bytes(done) +
                  " / " +
                  bytes(total)
          );
        });
      });
      String result;
      boolean success;
      try {
        result = job.run();
        success = true;
      } catch (Exception e) {
        result =
          "Interrupted: " + e.getMessage() + "\nResume from Transfer history.";
        success = false;
      } finally {
        Transfers.observe(null);
        Transfers.control.remove();
        active = null;
        busy.set(false);
        LinkService service = LinkService.instance;
        if (service != null) service.update(
          "Connected / files arrive automatically",
          0,
          -1,
          true
        );
      }
      Transfers.progress(
        success ? "Complete" : "Interrupted",
        result,
        success ? 1 : 0,
        1
      );
      String message = result;
      boolean ok = success;
      ui.post(() -> {
        if (activity.isDestroyed()) {
          State.message(activity.getApplicationContext(), message);
          return;
        }
        detail.setText(message);
        bar.setIndeterminate(false);
        if (ok) bar.setProgress(1000);
        amount.setText(ok ? "Complete" : "Saved for retry");
        if (dialog.isShowing()) {
          dialog.getButton(-1).setVisibility(android.view.View.GONE);
          dialog.getButton(-2).setText("Done");
        } else State.message(activity, message);
        if (completed != null) completed.run();
      });
    }, "WatchLink transfer").start();
  }

  static String bytes(long n) {
    if (n >= 1048576) return String.format(
      java.util.Locale.ROOT,
      "%.1f MB",
      n / 1048576.0
    );
    if (n >= 1024) return String.format(
      java.util.Locale.ROOT,
      "%.0f KB",
      n / 1024.0
    );
    return n + " B";
  }
}
