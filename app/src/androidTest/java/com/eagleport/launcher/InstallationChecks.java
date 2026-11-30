package com.eagleport.launcher;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Rect;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

/** Emulator-only instrumentation, delivered separately from the production APK. */
public final class InstallationChecks extends Instrumentation {

  private Bundle arguments;
  private final JSONArray checks = new JSONArray();
  private Context context;
  private android.content.SharedPreferences preferences;

  @Override
  public void onCreate(Bundle args) {
    arguments = args;
    start();
  }

  private void require(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
    checks.put(message);
  }

  @Override
  public void onStart() {
    Bundle result = new Bundle();
    try {
      context = getTargetContext();
      require(
        Build.FINGERPRINT.contains("generic") ||
          Build.HARDWARE.contains("goldfish") ||
          Build.HARDWARE.contains("ranchu"),
        "disposable Android emulator required"
      );
      preferences = context.getSharedPreferences(
        "eagleport_settings",
        Context.MODE_PRIVATE
      );
      if ("seed".equals(arguments.getString("phase"))) seed();
      else verify();
      result.putString("checks", checks.toString());
      result.putString("stream", "EaglePort release checks passed\n");
      finish(Activity.RESULT_OK, result);
    } catch (Throwable error) {
      result.putString("shortMsg", error.toString());
      result.putString("checks", checks.toString());
      result.putString("stream", android.util.Log.getStackTraceString(error));
      finish(Activity.RESULT_CANCELED, result);
    }
  }

  private void seed() throws Exception {
    List<ResolveInfo> apps = context
      .getPackageManager()
      .queryIntentActivities(
        new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
        0
      );
    JSONArray home = new JSONArray(),
      dock = new JSONArray();
    for (ResolveInfo info : apps) {
      if (
        info.activityInfo.packageName.equals(context.getPackageName())
      ) continue;
      String component = new ComponentName(
        info.activityInfo.packageName,
        info.activityInfo.name
      ).flattenToString();
      if (home.length() < 9) home.put(component);
      if (dock.length() < 4) dock.put(component);
    }
    require(home.length() > 0, "real installed applications available");
    require(
      preferences
        .edit()
        .putInt("schema", 3)
        .putBoolean("onboarded", true)
        .putBoolean("startup_pending", false)
        .putString("home_apps", home.toString())
        .putString("dock_apps", dock.toString())
        .putString("home_layout", "honey")
        .putString("library_layout", "grid")
        .putInt("icon_size", 92)
        .putString("theme", "emerald")
        .putInt("accent", 0xff37e6b0)
        .putString("performance", "performance")
        .putBoolean("feature_notifications", false)
        .putBoolean("auto_updates", false)
        .putBoolean("custom_wall", false)
        .commit(),
      "fixture settings written"
    );
    String[] keys = {
      "schema",
      "onboarded",
      "home_apps",
      "dock_apps",
      "home_layout",
      "library_layout",
      "icon_size",
      "theme",
      "accent",
      "performance",
      "feature_notifications",
      "auto_updates",
    };
    JSONObject snapshot = new JSONObject();
    for (String key : keys) snapshot.put(key, preferences.getAll().get(key));
    Files.write(
      new File(context.getFilesDir(), "installation-check.json").toPath(),
      snapshot.toString().getBytes(StandardCharsets.UTF_8)
    );
    // A byte-preservation sentinel, not a displayed wallpaper or user photograph.
    Files.write(
      new File(context.getFilesDir(), "wallpaper-v1.webp").toPath(),
      "EaglePort update preservation fixture".getBytes(StandardCharsets.UTF_8)
    );
    require(true, "compatible update state seeded before installation");
  }

  private View find(View view, java.util.function.Predicate<View> match) {
    if (match.test(view)) return view;
    if (view instanceof ViewGroup) for (
      int i = 0;
      i < ((ViewGroup) view).getChildCount();
      i++
    ) {
      View found = find(((ViewGroup) view).getChildAt(i), match);
      if (found != null) return found;
    }
    return null;
  }

  private void drag(float x1, float y1, float x2, float y2) {
    long down = SystemClock.uptimeMillis();
    for (int i = 0; i <= 12; i++) {
      int action =
        i == 0
          ? MotionEvent.ACTION_DOWN
          : i == 12
            ? MotionEvent.ACTION_UP
            : MotionEvent.ACTION_MOVE;
      MotionEvent event = MotionEvent.obtain(
        down,
        SystemClock.uptimeMillis(),
        action,
        x1 + ((x2 - x1) * i) / 12,
        y1 + ((y2 - y1) * i) / 12,
        0
      );
      sendPointerSync(event);
      event.recycle();
      SystemClock.sleep(18);
    }
    waitForIdleSync();
    SystemClock.sleep(500);
  }

  private void verify() throws Exception {
    JSONObject snapshot = new JSONObject(
      new String(
        Files.readAllBytes(
          new File(context.getFilesDir(), "installation-check.json").toPath()
        ),
        StandardCharsets.UTF_8
      )
    );
    for (Iterator<String> it = snapshot.keys(); it.hasNext(); ) {
      String key = it.next();
      require(
        snapshot
          .get(key)
          .toString()
          .equals(String.valueOf(preferences.getAll().get(key))),
        "preserved preference: " + key
      );
    }
    require(
      Arrays.equals(
        Files.readAllBytes(
          new File(context.getFilesDir(), "wallpaper-v1.webp").toPath()
        ),
        "EaglePort update preservation fixture".getBytes(StandardCharsets.UTF_8)
      ),
      "wallpaper file preserved byte for byte"
    );
    PackageInfo installed = context
      .getPackageManager()
      .getPackageInfo(
        context.getPackageName(),
        PackageManager.GET_SERVICES | PackageManager.GET_PERMISSIONS
      );
    require(
      (installed.applicationInfo.flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0,
      "actual installed release is not debuggable"
    );
    require(
      installed.versionName.equals("2.0.2"),
      "actual installed release is version 2.0.2"
    );
    if (
      installed.services != null
    ) for (ServiceInfo service : installed.services)
      require(
        !"android.permission.BIND_INPUT_METHOD".equals(service.permission),
        "no custom keyboard service: " + service.name
      );
    String ime = Settings.Secure.getString(
      context.getContentResolver(),
      Settings.Secure.DEFAULT_INPUT_METHOD
    );
    require(
      ime != null && !ime.startsWith(context.getPackageName() + "/"),
      "default Android keyboard retained"
    );
    Activity activity = startActivitySync(
      new Intent()
        .setClassName(
          context.getPackageName(),
          context.getPackageName() + ".MainActivity"
        )
        .setAction(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_HOME)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    );
    waitForIdleSync();
    SystemClock.sleep(1800);
    View decor = activity.getWindow().getDecorView();
    final View[] grid = new View[1];
    runOnMainSync(
      () ->
        grid[0] = find(decor, v ->
          android.text.TextUtils.equals(
            "Home application grid",
            v.getContentDescription()
          )
        )
    );
    require(
      grid[0] != null && grid[0].getWidth() > 0 && grid[0].getHeight() > 0,
      "release Home layout renders without optional access"
    );
    Rect bounds = new Rect();
    runOnMainSync(() -> grid[0].getGlobalVisibleRect(bounds));
    drag(
      bounds.centerX(),
      bounds.bottom - bounds.height() * .15f,
      bounds.centerX(),
      bounds.top + bounds.height() * .1f
    );
    final EditText[] search = new EditText[1];
    runOnMainSync(
      () -> search[0] = (EditText) find(decor, v -> v instanceof EditText)
    );
    require(search[0] != null, "release Library opens using the Home swipe");
    runOnMainSync(() -> {
      search[0].requestFocus();
      (
        (InputMethodManager) context.getSystemService(
          Context.INPUT_METHOD_SERVICE
        )
      ).showSoftInput(search[0], InputMethodManager.SHOW_IMPLICIT);
    });
    SystemClock.sleep(700);
    sendStringSync("camera");
    // The remote IME commits asynchronously after the app queue is idle.
    // Assert on the instrumentation thread so a test failure cannot crash main.
    final boolean[] committed = new boolean[1];
    for (int attempt = 0; attempt < 15; attempt++) {
      waitForIdleSync();
      runOnMainSync(
        () ->
          committed[0] = search[0]
            .getText()
            .toString()
            .toLowerCase(java.util.Locale.ROOT)
            .contains("camera")
      );
      if (committed[0]) break;
      SystemClock.sleep(200);
    }
    require(committed[0], "release Library accepts Android keyboard input");
    require(
      Objects.equals(
        ime,
        Settings.Secure.getString(
          context.getContentResolver(),
          Settings.Secure.DEFAULT_INPUT_METHOD
        )
      ),
      "launcher does not change the selected keyboard"
    );
    require(
      !preferences.getBoolean("feature_notifications", false) &&
        !preferences.getBoolean("auto_updates", false),
      "optional notification and background updates remain declined"
    );
    runOnMainSync(() -> activity.finish());
  }
}
