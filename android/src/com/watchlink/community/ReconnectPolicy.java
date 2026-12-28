package com.watchlink.community;

final class ReconnectPolicy {

  static long delay(int failures) {
    return Math.min(10000L, 1500L << Math.min(Math.max(0, failures), 3));
  }

  static boolean sameLaptop(
    String id,
    String pin,
    String foundId,
    String foundPin
  ) {
    return (
      id != null &&
      !id.isEmpty() &&
      pin != null &&
      pin.matches("[a-f0-9]{64}") &&
      id.equals(foundId) &&
      pin.equals(foundPin)
    );
  }
}
