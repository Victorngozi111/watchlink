package com.watchlink.community;

import android.app.admin.DeviceAdminReceiver;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

public final class PhoneLock extends DeviceAdminReceiver {
  private static ComponentName receiver(Context context) {
    return new ComponentName(context, PhoneLock.class);
  }

  static boolean isEnabled(Context context) {
    DevicePolicyManager manager = context.getSystemService(DevicePolicyManager.class);
    return manager.isAdminActive(receiver(context));
  }

  static Intent approval(Context context) {
    return new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
      .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, receiver(context))
      .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
        "Allow WatchLink to lock this phone when you say “lock phone” during hands-free listening.");
  }

  static boolean lock(Context context) {
    DevicePolicyManager manager = context.getSystemService(DevicePolicyManager.class);
    if (!manager.isAdminActive(receiver(context))) return false;
    try {
      manager.lockNow();
      return true;
    } catch (SecurityException error) {
      return false;
    }
  }
}
