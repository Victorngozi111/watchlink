package com.watchlink.community;

/** A live mask that never reveals the newest password character. */
final class MaskedText implements CharSequence {

  final CharSequence original;

  MaskedText(CharSequence value) {
    original = value == null ? "" : value;
  }

  public int length() {
    return original.length();
  }

  public char charAt(int index) {
    if (index < 0 || index >= length()) throw new IndexOutOfBoundsException();
    return '\u2022';
  }

  public CharSequence subSequence(int start, int end) {
    if (
      start < 0 || end > length() || start > end
    ) throw new IndexOutOfBoundsException();
    char[] mask = new char[end - start];
    java.util.Arrays.fill(mask, '\u2022');
    return new String(mask);
  }

  public String toString() {
    return subSequence(0, length()).toString();
  }
}
