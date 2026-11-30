package com.eagleport.launcher;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.provider.Settings;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.json.*;

/** Emulator-only instrumentation, delivered separately from the production APK. */
public final class InstallationChecks extends Instrumentation {

  // Valid four-pixel-square test wallpaper. Its bytes must survive both operations.
  private static final byte[] WALLPAPER = android.util.Base64.decode(
    "UklGRh4AAABXRUJQVlA4TBEAAAAvA8AAAAfQlTY0p/+BiOh/AAA=", android.util.Base64.DEFAULT
  );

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
        .putString("layout", "honey")
        .putInt("icon_size", 92)
        .putString("theme", "emerald")
        .putInt("accent", 0xff37e6b0)
        .putString("performance", "performance")
        .putBoolean("feature_notifications", false)
        .putBoolean("auto_updates", false)
        .putBoolean("custom_wall", true)
        .commit(),
      "fixture settings written"
    );
    String[] keys = {
      "schema",
      "onboarded",
      "home_apps",
      "dock_apps",
      "home_layout",
      "layout",
      "icon_size",
      "theme",
      "custom_wall",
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
    Files.write(
      new File(context.getFilesDir(), "wallpaper-v1.webp").toPath(),
      WALLPAPER
    );
    require(true, "compatible update state seeded before installation");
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
        WALLPAPER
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
    require(
      !preferences.getBoolean("feature_notifications", false) &&
        !preferences.getBoolean("auto_updates", false),
      "optional notification and background updates remain declined"
    );
  }
}
