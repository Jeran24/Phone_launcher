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
  private int navigationPadding;
  private String lastGeometry = "";
  private final Handler repeat = new Handler(Looper.getMainLooper());
  private final Runnable erase = new Runnable() {
    public void run() {
      send("⌫");
      repeat.postDelayed(this, 90);
    }
  };
  private Prefs prefs;
  private android.content.SharedPreferences appearance;
  private final Runnable refreshAppearance = () -> {
    if (keyboard != null && isInputViewShown()) build();
  };
  private final android.content.SharedPreferences.OnSharedPreferenceChangeListener appearanceListener =
    (p, key) -> {
      if (
        key != null &&
        (key.equals("theme") ||
          key.equals("accent") ||
          key.equals("light") ||
          key.startsWith("keyboard_"))
      ) {
        repeat.removeCallbacks(refreshAppearance);
        if (isInputViewShown()) repeat.postDelayed(refreshAppearance, 80);
      }
    };

  @Override
  public View onCreateInputView() {
    prefs = new Prefs(this);
    if (appearance == null) {
      appearance = getSharedPreferences("eagleport_settings", MODE_PRIVATE);
      appearance.registerOnSharedPreferenceChangeListener(appearanceListener);
    }
    keyboard = new LinearLayout(this);
    keyboard.setOrientation(LinearLayout.VERTICAL);
    if (Build.VERSION.SDK_INT >= 30) getWindow()
      .getWindow()
      .setDecorFitsSystemWindows(false);
    final LinearLayout input = keyboard;
    input.setOnApplyWindowInsetsListener((v, insets) -> {
      updateNavigationPadding(input);
      return insets;
    });
    input.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
      updateNavigationPadding(input)
    );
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
  }

  @Override
  public void onStartInputView(EditorInfo info, boolean restarting) {
    super.onStartInputView(info, restarting);
    if (keyboard != null) build();
  }

  private int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  private void updateNavigationPadding(LinearLayout input) {
    if (keyboard != input || !input.isAttachedToWindow()) return;
    WindowInsets insets = input.getRootWindowInsets();
    if (
      insets == null || getWindow() == null || getWindow().getWindow() == null
    ) return;
    int reserved =
      android.os.Build.VERSION.SDK_INT >= 30
        ? insets
            .getInsetsIgnoringVisibility(
              WindowInsets.Type.systemBars() |
                WindowInsets.Type.mandatorySystemGestures()
            )
            .bottom
        : insets.getStableInsetBottom();
    View decor = getWindow().getWindow().getDecorView();
    int[] position = new int[2];
    input.getLocationInWindow(position);
    int gap = Math.max(0, decor.getHeight() - position[1] - input.getHeight());
    int next = Math.max(0, reserved - gap);
    if (navigationPadding != next) {
      navigationPadding = next;
      input.post(() -> {
        if (keyboard != input || !input.isAttachedToWindow()) return;
        input.setPadding(dp(4), dp(6), dp(4), dp(6) + navigationPadding);
        input.requestLayout();
        decor.requestLayout();
      });
    }
    if (
      (getApplicationInfo().flags &
        android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) !=
        0 &&
      input.getChildCount() == 4 &&
      input.getChildAt(3).getHeight() > 0
    ) {
      int bottom = input.getChildAt(3).getBottom();
      int windowBottom = position[1] + bottom;
      input.getLocationOnScreen(position);
      String geometry =
        "keysBottom=" +
        bottom +
        " contentBottom=" +
        (input.getHeight() - input.getPaddingBottom()) +
        " windowKeysBottom=" +
        windowBottom +
        " safeWindowBottom=" +
        (decor.getHeight() - reserved) +
        " screenTop=" +
        position[1] +
        " rowTop=" +
        input.getChildAt(0).getTop() +
        " rowHeight=" +
        input.getChildAt(0).getHeight();
      if (!geometry.equals(lastGeometry)) {
        lastGeometry = geometry;
        android.util.Log.d("EaglePortKeyboardLayout", geometry);
      }
    }
  }

  private void build() {
    repeat.removeCallbacks(erase);
    keyboard.removeAllViews();
    boolean light = prefs.bool("light", false);
    int accent = 0xff00dcff,
      base = 0xff03274b;
    switch (prefs.str("theme", "ocean")) {
      case "emerald":
        base = 0xff032621;
        accent = 0xff37e6b0;
        break;
      case "violet":
        base = 0xff160e36;
        accent = 0xffbd96ff;
        break;
      case "sunset":
        base = 0xff341326;
        accent = 0xffffb075;
        break;
      case "midnight":
        base = 0xff080f1c;
        accent = 0xff9eb8d5;
        break;
    }
    if (prefs.num("accent", 0) != 0) accent = prefs.num("accent", 0);
    if (light) base = Glass.blend(base, Color.WHITE, .85f);
    keyboard.setBackgroundColor(base);
    keyboard.setPadding(dp(4), dp(6), dp(4), dp(6) + navigationPadding);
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
        button.setTextSize(
          Math.max(12, Math.min(24, prefs.num("keyboard_key_size", 17)))
        );
        button.setTextColor(light ? 0xff12364e : Color.WHITE);
        button.setAllCaps(false);
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setAutoSizeTextTypeUniformWithConfiguration(
          10,
          Math.max(12, Math.min(24, prefs.num("keyboard_key_size", 17))),
          1,
          android.util.TypedValue.COMPLEX_UNIT_SP
        );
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
          if (prefs.bool("keyboard_sound", false)) {
            android.media.AudioManager audio =
              (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            if (audio != null) audio.playSoundEffect(
              android.media.AudioManager.FX_KEY_CLICK
            );
          }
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
        else c.deleteSurroundingTextInCodePoints(1, 0);
        return;
      case "⇧":
        long now = SystemClock.uptimeMillis();
        if (caps) {
          caps = false;
          shift = false;
        } else if (shift && now - lastShift < 350) {
          caps = true;
          shift = false;
        } else shift = !shift;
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
    if (
      appearance != null
    ) appearance.unregisterOnSharedPreferenceChangeListener(appearanceListener);
    super.onDestroy();
  }
}
