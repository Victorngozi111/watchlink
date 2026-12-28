package com.watchlink.community;

import java.util.*;

final class CommandIndex {

  static final java.util.regex.Pattern BREAKS = java.util.regex.Pattern.compile(
    "[^\\p{L}\\p{N}']+"
  );

  static final class Node {

    final Map<String, Node> children = new HashMap<>();
    String phrase, action;
  }

  static final class Match {

    final String phrase, action;
    final int start, end;
    final boolean quick;

    Match(Node node, int from, int to) {
      phrase = node.phrase;
      action = node.action;
      start = from;
      end = to;
      quick = !"unlock".equals(action) && node.children.isEmpty();
    }

    double confidence(double[] words) {
      if (
        words == null || start < 0 || end > words.length || start == end
      ) return 0;
      double sum = 0;
      for (int i = start; i < end; i++) sum += words[i];
      return sum / (end - start);
    }
  }

  final Map<String, String> commands;
  final Node root = new Node();
  final Map<String, Match> exact;

  static String clean(String text) {
    return BREAKS.matcher(text.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
  }

  CommandIndex(Map<String, String> source) {
    LinkedHashMap<String, String> copy = new LinkedHashMap<>();
    for (Map.Entry<String, String> row : source.entrySet()) {
      String phrase = clean(row.getKey());
      if (!phrase.isEmpty()) copy.put(phrase, row.getValue());
    }
    commands = Collections.unmodifiableMap(copy);
    for (Map.Entry<String, String> row : copy.entrySet()) {
      Node node = root;
      for (String word : row.getKey().split(" "))
        node = node.children.computeIfAbsent(word, key -> new Node());
      node.phrase = row.getKey();
      node.action = row.getValue();
    }
    Map<String, Match> direct = new HashMap<>();
    for (String phrase : copy.keySet()) {
      String[] words = phrase.split(" ");
      Node node = root;
      for (String word : words) node = node.children.get(word);
      direct.put(phrase, new Match(node, 0, words.length));
    }
    exact = Collections.unmodifiableMap(direct);
  }

  Match match(String spoken) {
    Match direct = exact.get(spoken);
    if (direct != null) return direct;
    String normalized = clean(spoken);
    direct = exact.get(normalized);
    if (direct != null) return direct;
    if (normalized.isEmpty()) return null;
    String[] words = normalized.split(" ");
    Match best = null;
    // Whole words only. Prefer the longest phrase, then the first spoken match.
    for (int start = 0; start < words.length; start++) {
      Node node = root;
      for (int end = start; end < words.length; end++) {
        node = node.children.get(words[end]);
        if (node == null) break;
        if (
          node.action != null &&
          (best == null || end - start + 1 > best.end - best.start)
        ) best = new Match(node, start, end + 1);
      }
    }
    return best;
  }

  String find(String spoken) {
    String direct = commands.get(spoken);
    if (direct != null) return direct;
    Match found = match(spoken);
    return found == null ? "" : found.action;
  }

  boolean safePartial(String phrase) {
    Match found = match(phrase);
    return found != null && found.quick;
  }

  List<String> grammarPhrases() {
    List<String> phrases = new ArrayList<>();
    for (String phrase : commands.keySet()) {
      phrases.add(phrase);
      phrases.add("[unk] " + phrase + " [unk]");
      phrases.add("hello " + phrase + " there");
      phrases.add("just " + phrase + " there");
      phrases.add("please " + phrase + " now");
      phrases.add("can you " + phrase + " please");
    }
    phrases.add("[unk]");
    return phrases;
  }
}
