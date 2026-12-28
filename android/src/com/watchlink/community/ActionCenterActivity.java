package com.watchlink.community;

import android.app.AlertDialog;
import android.content.*;
import android.content.pm.*;
import android.os.Bundle;
import android.widget.*;
import java.util.*;
import org.json.*;

public class ActionCenterActivity extends PanelActivity {

  public void onCreate(Bundle b) {
    super.onCreate(b);
    draw();
  }

  void draw() {
    page("Commands");
    text(
      "Pick an action and give it a phrase. Tap any command to change or remove it."
    );
    action("Add command", () -> edit(-1));
    action("Open an app by name", () ->
      pickApp(pkg -> edit(-1, pkg, label("app:" + pkg)))
    );
    action("Change password", () -> password("toolsPassword", "App password"));
    JSONArray rows = Actions.rules(this);
    for (int i = 0; i < rows.length(); i++) {
      final int index = i;
      JSONObject row = rows.optJSONObject(i);
      action(
        row.optString("phrase") +
          "     /     " +
          label(row.optString("action")),
        () -> edit(index)
      );
    }
    action("Done", this::finish);
  }

  String label(String id) {
    if (id.startsWith("app:")) try {
      return getPackageManager()
        .getApplicationLabel(
          getPackageManager().getApplicationInfo(id.substring(4), 0)
        )
        .toString();
    } catch (Exception ignored) {}
    for (int i = 0; i < Actions.IDS.length; i++) if (
      id.equals(Actions.IDS[i])
    ) return Actions.LABELS[i];
    return id;
  }

  void edit(int index) {
    edit(index, null, null);
  }

  void edit(int index, String appPackage, String appName) {
    JSONArray rows = Actions.rules(this);
    JSONObject row = index < 0 ? new JSONObject() : rows.optJSONObject(index);
    LinearLayout form = new LinearLayout(this);
    form.setOrientation(1);
    form.setPadding(28, 12, 28, 12);
    EditText phrase = new EditText(this);
    phrase.setHint("Spoken phrase");
    phrase.setSingleLine(true);
    phrase.setText(row.optString("phrase"));
    if (appPackage != null) phrase.setText(
      "open " +
        appName.toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", "").trim()
    );
    form.addView(phrase);
    Spinner selected = new Spinner(this);
    selected.setAdapter(
      new ArrayAdapter<String>(
        this,
        android.R.layout.simple_spinner_dropdown_item,
        Actions.LABELS
      )
    );
    for (int i = 0; i < Actions.IDS.length; i++) if (
      row.optString("action").startsWith(Actions.IDS[i])
    ) selected.setSelection(i);
    if (appPackage != null) selected.setSelection(Actions.IDS.length - 1);
    form.addView(selected);
    if (appPackage != null) {
      TextView appLabel = new TextView(this);
      appLabel.setText(appName);
      form.addView(appLabel);
    }
    AlertDialog.Builder builder = new AlertDialog.Builder(this)
      .setTitle(index < 0 ? "New voice action" : "Edit voice action")
      .setView(form)
      .setPositiveButton("Save", null)
      .setNegativeButton("Cancel", null);
    if (index >= 0) builder.setNeutralButton("Delete", (d, w) -> {
      rows.remove(index);
      Actions.save(this, rows);
      draw();
    });
    AlertDialog dialog = builder.create();
    dialog.setOnShowListener(d ->
      dialog.getButton(-1).setOnClickListener(v -> {
        String spoken = phrase
          .getText()
          .toString()
          .toLowerCase(Locale.ROOT)
          .trim()
          .replaceAll("\\s+", " ");
        if (
          CommandIndex.clean(spoken).length() < 2 ||
          !spoken.matches("[a-z' ]{2,60}")
        ) {
          phrase.setError("Use a short English phrase");
          return;
        }
        for (int i = 0; i < rows.length(); i++) if (
          i != index && spoken.equals(rows.optJSONObject(i).optString("phrase"))
        ) {
          phrase.setError("Phrase already used");
          return;
        }
        String action = Actions.IDS[selected.getSelectedItemPosition()];
        if ("app".equals(action) && appPackage != null) saveRule(
          rows,
          index,
          spoken,
          "app:" + appPackage
        );
        else if ("app".equals(action)) pickApp(pkg ->
          saveRule(rows, index, spoken, "app:" + pkg)
        );
        else saveRule(rows, index, spoken, action);
        dialog.dismiss();
      })
    );
    dialog.show();
  }

  interface Choice {
    void choose(String pkg);
  }

  void pickApp(Choice choice) {
    List<ResolveInfo> apps = getPackageManager().queryIntentActivities(
      new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
      0
    );
    apps.sort((a, b) ->
      a
        .loadLabel(getPackageManager())
        .toString()
        .compareToIgnoreCase(b.loadLabel(getPackageManager()).toString())
    );
    String[] names = new String[apps.size()];
    for (int i = 0; i < apps.size(); i++) names[i] = apps
      .get(i)
      .loadLabel(getPackageManager())
      .toString();
    new AlertDialog.Builder(this)
      .setTitle("Choose app")
      .setItems(names, (d, w) ->
        choice.choose(apps.get(w).activityInfo.packageName)
      )
      .show();
  }

  void saveRule(JSONArray rows, int index, String phrase, String action) {
    try {
      JSONObject rule = new JSONObject()
        .put("phrase", phrase)
        .put("action", action);
      if (index < 0) rows.put(rule);
      else rows.put(index, rule);
      Actions.save(this, rows);
      draw();
    } catch (Exception e) {
      State.message(this, e.getMessage());
    }
  }

  void password(String key, String title) {
    LinearLayout form = new LinearLayout(this);
    form.setOrientation(1);
    form.setPadding(28, 12, 28, 12);
    EditText old = new EditText(this),
      next = new EditText(this),
      again = new EditText(this);
    for (EditText field : new EditText[] { old, next, again }) {
      field.setSingleLine(true);
      Passwords.mask(field);
      form.addView(field);
    }
    old.setHint("Current password");
    next.setHint("New password");
    again.setHint("Confirm password");
    AlertDialog dialog = new AlertDialog.Builder(this)
      .setTitle(title)
      .setView(form)
      .setPositiveButton("Save", null)
      .setNegativeButton("Cancel", null)
      .create();
    dialog.setOnShowListener(d ->
      dialog.getButton(-1).setOnClickListener(v -> {
        String previous = old.getText().toString(),
          value = next.getText().toString();
        if (value.length() < 8 || !value.equals(again.getText().toString())) {
          again.setError("Use 8 or more characters and match both fields");
          return;
        }
        dialog.getButton(-1).setEnabled(false);
        new Thread(() -> {
          try {
            if (!Passwords.matches(this, key, previous)) {
              runOnUiThread(() -> {
                if (
                  isFinishing() || isDestroyed() || !dialog.isShowing()
                ) return;
                old.setText("");
                next.setText("");
                again.setText("");
                dialog.dismiss();
                State.message(this, "Current password did not match");
                finish();
              });
              return;
            }
            Passwords.set(this, key, value);
            runOnUiThread(() -> {
              dialog.dismiss();
              State.message(this, "Password saved");
            });
          } catch (Exception e) {
            runOnUiThread(() -> {
              dialog.getButton(-1).setEnabled(true);
              old.setError(e.getMessage());
            });
          }
        }, "Save password").start();
      })
    );
    dialog.show();
  }
}
