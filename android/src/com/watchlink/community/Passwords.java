package com.watchlink.community;

import android.content.Context;
import android.util.Base64;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.PBEKeySpec;

final class Passwords {

  static void mask(android.widget.EditText field) {
    field.setInputType(129);
    field.setTransformationMethod(
      new android.text.method.TransformationMethod() {
        public CharSequence getTransformation(
          CharSequence text,
          android.view.View view
        ) {
          return new MaskedText(text);
        }

        public void onFocusChanged(
          android.view.View view,
          CharSequence text,
          boolean focused,
          int direction,
          android.graphics.Rect previous
        ) {}
      }
    );
    field.setImeOptions(
      android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING |
        android.view.inputmethod.EditorInfo.IME_ACTION_DONE
    );
  }

  static byte[] derive(String value, byte[] salt) throws Exception {
    return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
      .generateSecret(new PBEKeySpec(value.toCharArray(), salt, 600000, 256))
      .getEncoded();
  }

  static boolean matches(Context c, String key, String value) {
    try {
      String stored = State.prefs(c).getString(key, null);
      if (stored == null) return false;
      String[] parts = stored.split(":");
      return MessageDigest.isEqual(
        Base64.decode(parts[1], 0),
        derive(value, Base64.decode(parts[0], 0))
      );
    } catch (Exception e) {
      return false;
    }
  }

  static String encode(String value) throws Exception {
    byte[] salt = new byte[16];
    new SecureRandom().nextBytes(salt);
    return (
      Base64.encodeToString(salt, 2) +
      ":" +
      Base64.encodeToString(derive(value, salt), 2)
    );
  }

  static void set(Context c, String key, String value) throws Exception {
    byte[] salt = new byte[16];
    new SecureRandom().nextBytes(salt);
    State.prefs(c)
      .edit()
      .putString(
        key,
        Base64.encodeToString(salt, 2) +
          ":" +
          Base64.encodeToString(derive(value, salt), 2)
      )
      .apply();
  }
}
