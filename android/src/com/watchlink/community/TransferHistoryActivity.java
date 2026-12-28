package com.watchlink.community;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import org.json.*;

public class TransferHistoryActivity extends PanelActivity {

  public void onCreate(Bundle b) {
    super.onCreate(b);
    draw();
  }

  protected void onResume() {
    super.onResume();
    draw();
  }

  void draw() {
    page("Transfer history");
    action("Refresh", this::draw);
    Transfers.Progress p = Transfers.current;
    if (TransferDialog.busy.get()) text(
      p.stage +
        " · " +
        p.name +
        (p.total > 0
          ? " · " + Math.min(100, (p.done * 100) / p.total) + "%"
          : "")
    );
    if (TransferDialog.active != null) action("Resume active transfer", () -> {
      if (TransferDialog.active != null) TransferDialog.active.paused = false;
    });
    JSONArray rows = Jobs.all(this);
    if (rows.length() == 0) text("No transfers yet");
    for (int i = 0; i < rows.length(); i++) try {
      JSONObject job = rows.getJSONObject(i);
      text(job.getString("name") + " · " + job.optString("state"));
      if (job.has("error") && !"complete".equals(job.optString("state"))) text(
        job.optString("error")
      );
      if ("complete".equals(job.optString("state"))) action("Open", () ->
        open(job)
      );
      else if (job.has("size")) action("Resume / retry", () ->
        TransferDialog.start(this, () -> Jobs.retry(this, job), this::draw)
      );
      else text("Share this file again to retry");
    } catch (Exception ignored) {}
    action("Back", this::finish);
  }

  void open(JSONObject job) {
    try {
      String raw = job.optString("uri", job.optString("source"));
      if (raw.isEmpty()) throw new Exception(
        "Open the file from its original app"
      );
      Uri uri = Uri.parse(raw);
      String type = getContentResolver().getType(uri);
      startActivity(
        new Intent(Intent.ACTION_VIEW)
          .setDataAndType(uri, type == null ? "*/*" : type)
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      );
    } catch (Exception e) {
      State.message(this, "File unavailable: " + e.getMessage());
    }
  }
}
