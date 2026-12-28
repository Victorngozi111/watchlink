package com.watchlink.community;

import android.content.*;
import android.content.pm.*;
import android.graphics.drawable.Icon;
import java.util.*;
import org.json.*;

final class Actions {

  static final String[] IDS = {
    "play",
    "pause",
    "next",
    "previous",
    "volume_up",
    "volume_down",
    "send",
    "receive",
    "history",
    "lock",
    "app",
  };
  static final String[] LABELS = {
    "Play music",
    "Pause music",
    "Next song",
    "Previous song",
    "Volume up",
    "Volume down",
    "Choose files",
    "Receive files",
    "Open history",
    "Lock WatchLink",
    "Open an app",
  };

  static JSONArray rules(Context c) {
    try {
      String stored = State.prefs(c).getString("voiceRules", null);
      if (stored != null) return new JSONArray(stored);
      JSONArray rows = new JSONArray();
      String[][] defaults = {
        { "play", "play" },
        { "pause", "pause" },
        { "next song", "next" },
        { "skip", "next" },
        { "previous song", "previous" },
        { "volume up", "volume_up" },
        { "volume down", "volume_down" },
        { "send files", "send" },
        { "receive files", "receive" },
        { "lock watchlink", "lock" },
      };
      for (String[] r : defaults)
        rows.put(new JSONObject().put("phrase", r[0]).put("action", r[1]));
      return rows;
    } catch (JSONException e) {
      return new JSONArray();
    }
  }

  static final class Catalog {

    final long version;
    final CommandIndex index;
    final String grammar;

    Catalog(long v, JSONArray rows) {
      version = v;
      LinkedHashMap<String, String> map = new LinkedHashMap<>();
      for (int i = 0; i < rows.length(); i++) {
        JSONObject row = rows.optJSONObject(i);
        map.put(row.optString("phrase"), row.optString("action"));
      }
      index = new CommandIndex(map);
      grammar = new JSONArray(index.grammarPhrases()).toString();
    }
  }

  static volatile Catalog cached;

  static Catalog catalog(Context c) {
    long version = State.prefs(c).getLong("rulesVersion", 0);
    Catalog current = cached;
    if (current != null && current.version == version) return current;
    synchronized (Actions.class) {
      current = cached;
      if (current == null || current.version != version) cached = current =
        new Catalog(version, rules(c));
      return current;
    }
  }

  static String grammar(Context c) {
    return catalog(c).grammar;
  }

  static String find(Context c, String text) {
    return catalog(c).index.find(text);
  }

  static boolean partialSafe(Context c, String phrase) {
    return catalog(c).index.safePartial(phrase);
  }

  static void save(Context c, JSONArray rows) {
    State.prefs(c)
      .edit()
      .putString("voiceRules", rows.toString())
      .putLong("rulesVersion", System.currentTimeMillis())
      .apply();
  }
}
