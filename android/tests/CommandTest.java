package com.watchlink.community;

import java.util.LinkedHashMap;
import java.util.Map;

public class CommandTest {
  static void check(boolean valid) {
    if (!valid) throw new AssertionError();
  }

  public static void main(String[] args) {
    Map<String, String> rules = new LinkedHashMap<>();
    rules.put("next song", "next");
    rules.put("turn it up", "volume_up");
    CommandIndex index = new CommandIndex(rules);
    check("volume_up".equals(index.commands.get(CommandIndex.clean("TURN it  up!"))));
    check("next".equals(index.commands.get(CommandIndex.clean("Next song"))));
    check(index.commands.get(CommandIndex.clean("don't play next song")) == null);
    rules.remove("turn it up");
    rules.put("louder", "volume_up");
    CommandIndex edited = new CommandIndex(rules);
    check(!edited.commands.containsKey("turn it up"));
    check("volume_up".equals(edited.commands.get("louder")));
    System.out.println("Custom phrases, default commands, exact matching and edits passed.");
  }
}
