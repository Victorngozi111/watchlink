package com.watchlink.community;

import android.app.Activity;
import android.widget.*;

class PanelActivity extends Activity {

  protected void onCreate(android.os.Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
  }

  protected void onStop() {
    super.onStop();
    if (
      !(this instanceof MainActivity) &&
      !isFinishing() &&
      !isChangingConfigurations()
    ) {
      State.requireUnlock = true;
      finish();
    }
  }

  LinearLayout panel;

  void page(String title) {
    panel = new LinearLayout(this);
    panel.setOrientation(1);
    panel.setBackgroundColor(Ui.BG);
    ScrollView s = new ScrollView(this);
    s.setFillViewport(true);
    s.addView(panel);
    setContentView(s);
    Ui.inset(this, panel, 20);
    TextView h = Ui.text(this, title, 28, Ui.TEXT);
    h.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 20));
    panel.addView(h);
  }

  void text(String value) {
    TextView t = Ui.text(this, value, 14, Ui.MUTED);
    t.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 10));
    panel.addView(t);
  }

  void action(String title, Runnable run) {
    Button b = Ui.button(this, title, false, run);
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
      -1,
      Ui.dp(this, 54)
    );
    p.bottomMargin = Ui.dp(this, 10);
    panel.addView(b, p);
  }
}
