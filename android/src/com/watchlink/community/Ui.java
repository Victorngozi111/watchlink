package com.watchlink.community;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

final class Ui {

  static final int BG = Color.rgb(6, 13, 25),
    CARD = Color.rgb(20, 31, 48),
    LINE = Color.rgb(41, 56, 77),
    GOLD = Color.rgb(77, 188, 255),
    TEXT = Color.rgb(238, 243, 251),
    MUTED = Color.rgb(173, 193, 209);

  static int dp(Context c, float n) {
    return Math.round(n * c.getResources().getDisplayMetrics().density);
  }

  static GradientDrawable surface(Context c, int color, int radius) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(c, radius));
    d.setStroke(dp(c, 1), LINE);
    return d;
  }

  static void inset(Activity a, View root, int padding) {
    a.getWindow().setStatusBarColor(BG);
    a.getWindow().setNavigationBarColor(BG);
    root.setOnApplyWindowInsetsListener((v, insets) -> {
      android.graphics.Insets bars = insets.getInsets(
        WindowInsets.Type.systemBars()
      );
      int p = dp(a, padding);
      v.setPadding(
        p + bars.left,
        p + bars.top,
        p + bars.right,
        p + bars.bottom
      );
      return insets;
    });
    root.requestApplyInsets();
  }

  static TextView text(Context c, String value, int size, int color) {
    TextView t = new TextView(c);
    t.setText(value);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setFontFeatureSettings("kern");
    return t;
  }

  static Button button(
    Context c,
    String title,
    boolean primary,
    Runnable action
  ) {
    Button b = new Button(c);
    b.setText(title);
    b.setAllCaps(false);
    b.setTextSize(15);
    b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    b.setTextColor(primary ? BG : TEXT);
    b.setMinHeight(0);
    b.setMinimumHeight(0);
    b.setStateListAnimator(null);
    b.setElevation(0);
    b.setPadding(dp(c, 16), 0, dp(c, 16), 0);
    b.setBackground(
      new RippleDrawable(
        ColorStateList.valueOf(0x33ffffff),
        surface(c, primary ? GOLD : CARD, 16),
        null
      )
    );
    b.setOnClickListener(v -> action.run());
    return b;
  }

  static LinearLayout tile(
    Context c,
    String icon,
    String title,
    String subtitle,
    boolean primary,
    Runnable action
  ) {
    LinearLayout tile = new LinearLayout(c);
    tile.setOrientation(1);
    tile.setPadding(dp(c, 18), dp(c, 17), dp(c, 18), dp(c, 17));
    tile.setBackground(
      new RippleDrawable(
        ColorStateList.valueOf(0x22ffffff),
        surface(c, primary ? Color.rgb(12, 49, 89) : CARD, 20),
        null
      )
    );
    TextView glyph = text(c, icon, 25, GOLD);
    glyph.setPadding(0, 0, 0, dp(c, 14));
    tile.addView(glyph);
    TextView name = text(c, title, 18, TEXT);
    name.setTypeface(Typeface.create("sans-serif-medium", 0));
    tile.addView(name);
    TextView sub = text(c, subtitle, 12, MUTED);
    sub.setPadding(0, dp(c, 4), 0, 0);
    tile.addView(sub);
    tile.setOnClickListener(v -> action.run());
    tile.setClickable(true);
    return tile;
  }
}
