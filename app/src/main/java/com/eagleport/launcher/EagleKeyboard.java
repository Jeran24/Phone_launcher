package com.eagleport.launcher;

import android.graphics.Color;
import android.inputmethodservice.InputMethodService;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

/** Optional offline IME. No dictionaries, input logging, persistence or network requests. */
public final class EagleKeyboard extends InputMethodService {

  private boolean shift, caps, symbols, password;
  private long lastShift;
  private LinearLayout keyboard;
  private final Handler repeat = new Handler(Looper.getMainLooper());
  private final Runnable erase = new Runnable() {
    public void run() {
      send("⌫");
      repeat.postDelayed(this, 90);
    }
  };
  private Prefs prefs;

  @Override
  public View onCreateInputView() {
    prefs = new Prefs(this);
    keyboard = new LinearLayout(this);
    keyboard.setOrientation(LinearLayout.VERTICAL);
    build();
    return keyboard;
  }

  @Override
  public void onStartInput(EditorInfo info, boolean restarting) {
    super.onStartInput(info, restarting);
    int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
    password =
      variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
      variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
      variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
    shift = false;
    caps = false;
    symbols =
      (info.inputType & InputType.TYPE_MASK_CLASS) ==
      InputType.TYPE_CLASS_NUMBER;
    if (keyboard != null) build();
  }

  private int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  private void build() {
    keyboard.removeAllViews();
    boolean light = prefs.bool("light", false);
    int accent = prefs.num("accent", 0);
    if (accent == 0) accent = 0xff00dcff;
    int base = light ? 0xffd5edf7 : 0xff03274b;
    keyboard.setBackgroundColor(base);
    keyboard.setPadding(dp(4), dp(6), dp(4), dp(6));
    String[] rows = symbols
      ? new String[] {
          "1234567890",
          "@#$%&*()-+",
          "!\"':;/?.,",
          "ABC|🌐|Space|⌫|Enter",
        }
      : new String[] {
          "qwertyuiop",
          "asdfghjkl",
          "⇧zxcvbnm⌫",
          "123|🌐|Space|Enter",
        };
    int height = dp(
      Math.max(180, Math.min(340, prefs.num("keyboard_height", 240)))
    );
    for (String row : rows) {
      LinearLayout line = new LinearLayout(this);
      keyboard.addView(line, new LinearLayout.LayoutParams(-1, height / 4));
      String[] keys = row.contains("|") ? row.split("\\|") : row.split("");
      for (String key : keys) {
        if (key.isEmpty()) continue;
        Button button = new Button(this);
        String label =
          !symbols && (shift || caps) && key.length() == 1
            ? key.toUpperCase(java.util.Locale.ROOT)
            : key;
        button.setText(label);
        button.setTextSize(17);
        button.setTextColor(light ? 0xff12364e : Color.WHITE);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(0, 0, 0, 0);
        button.setBackground(Glass.panel(base, accent, dp(8), 90, 55, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
          0,
          -1,
          key.equals("Space") ? 3 : 1
        );
        lp.setMargins(dp(2), dp(2), dp(2), dp(2));
        line.addView(button, lp);
        button.setContentDescription(
          key.equals("⌫")
            ? "Backspace"
            : key.equals("🌐")
              ? "Switch keyboard"
              : key
        );
        button.setOnClickListener(v -> {
          if (prefs.bool("keyboard_vibration", false)) v.performHapticFeedback(
            HapticFeedbackConstants.KEYBOARD_TAP
          );
          send(key);
        });
        if (key.equals("⌫")) button.setOnTouchListener((v, e) -> {
          if (
            e.getActionMasked() == MotionEvent.ACTION_DOWN
          ) repeat.postDelayed(erase, 400);
          else if (
            e.getActionMasked() == MotionEvent.ACTION_UP ||
            e.getActionMasked() == MotionEvent.ACTION_CANCEL
          ) repeat.removeCallbacks(erase);
          return false;
        });
      }
    }
  }

  private void send(String key) {
    InputConnection c = getCurrentInputConnection();
    if (c == null) return;
    switch (key) {
      case "⌫":
        CharSequence selected = c.getSelectedText(0);
        if (selected != null && selected.length() > 0) c.commitText("", 1);
        else c.deleteSurroundingText(1, 0);
        return;
      case "⇧":
        long now = SystemClock.uptimeMillis();
        caps = now - lastShift < 350 && !caps;
        shift = !shift;
        lastShift = now;
        build();
        return;
      case "123":
        symbols = true;
        build();
        return;
      case "ABC":
        symbols = false;
        build();
        return;
      case "🌐":
        (
          (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)
        ).showInputMethodPicker();
        return;
      case "Space":
        c.commitText(" ", 1);
        return;
      case "Enter":
        EditorInfo info = getCurrentInputEditorInfo();
        int action = info.imeOptions & EditorInfo.IME_MASK_ACTION;
        if (
          action != EditorInfo.IME_ACTION_NONE &&
          action != EditorInfo.IME_ACTION_UNSPECIFIED &&
          (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0
        ) c.performEditorAction(action);
        else c.commitText("\n", 1);
        return;
      default:
        c.commitText(
          !symbols && (shift || caps)
            ? key.toUpperCase(java.util.Locale.ROOT)
            : key,
          1
        );
        if (shift && !caps) {
          shift = false;
          build();
        }
    }
  }

  @Override
  public void onFinishInputView(boolean finishing) {
    repeat.removeCallbacksAndMessages(null);
    super.onFinishInputView(finishing);
  }

  @Override
  public void onDestroy() {
    repeat.removeCallbacksAndMessages(null);
    super.onDestroy();
  }
}
