package com.eagleport.launcher;

import android.content.Context;

/** Preserves chosen preferences while safety reductions affect only the effective profile. */
final class PerformanceProfile {

  final String name, selected;
  final boolean lite;
  final Compatibility device;
  private final Prefs prefs;
  private static long constrainedUntil;

  static void memoryPressure() {
    constrainedUntil = android.os.SystemClock.elapsedRealtime() + 120000;
  }

  PerformanceProfile(Context context, Prefs p) {
    prefs = p;
    device = new Compatibility(context);
    selected = Compatibility.normalize(p.str("performance", "auto"));
    boolean pressure =
      device.pressure ||
      device.thermalLimited ||
      android.os.SystemClock.elapsedRealtime() < constrainedUntil;
    if (pressure) constrainedUntil =
      android.os.SystemClock.elapsedRealtime() + 120000;
    boolean weak =
      device.lowRam ||
      (device.totalRam > 0 && device.totalRam <= 1500L * 1024 * 1024) ||
      device.processors <= 2;
    name = pressure
      ? "performance"
      : device.batterySaver
        ? "battery"
        : selected.equals("auto")
          ? weak
            ? "performance"
            : "balanced"
          : selected;
    lite = name.equals("performance") || name.equals("battery");
  }

  boolean feature(String key) {
    if (key.equals("widgets") || key.equals("notifications")) return prefs.bool(
      "feature_" + key,
      !key.equals("notifications")
    );
    if (key.equals("blur")) return (
      device.blur &&
      !lite &&
      (name.equals("quality") ||
        (name.equals("custom") && prefs.bool("feature_blur", false)))
    );
    if (name.equals("custom")) return prefs.bool("feature_" + key, true);
    if (key.equals("high_quality")) return name.equals("quality");
    if (
      key.equals("animations") ||
      key.equals("recent_animations") ||
      key.equals("background")
    ) return !lite && prefs.bool("feature_" + key, true);
    if (key.equals("glass")) return !lite;
    return true;
  }

  int cacheKb() {
    return name.equals("custom")
      ? Math.max(512, Math.min(16384, prefs.num("cache_kb", 4096)))
      : lite
        ? 1024
        : name.equals("quality")
          ? 8192
          : 4096;
  }

  int wallpaperEdge() {
    return name.equals("custom")
      ? Math.max(480, Math.min(2560, prefs.num("wallpaper_edge", 1280)))
      : lite
        ? 720
        : feature("high_quality")
          ? 1920
          : 1280;
  }

  int glassQuality() {
    if (!feature("glass")) return 0;
    int limit = lite
      ? 0
      : name.equals("quality") || name.equals("custom")
        ? 2
        : 1;
    return Math.min(limit, quality(prefs.str("glass_quality", "high")));
  }

  int gradientQuality() {
    return Math.min(
      glassQuality(),
      quality(prefs.str("gradient_quality", "high"))
    );
  }

  int shadowDp() {
    int limit = lite
      ? 0
      : name.equals("quality") || name.equals("custom")
        ? 3
        : 1;
    return Math.min(
      limit,
      quality(prefs.str("shadow_quality", "low")) == 2
        ? 3
        : quality(prefs.str("shadow_quality", "low"))
    );
  }

  private static int quality(String value) {
    return value.equals("off") ? 0 : value.equals("low") ? 1 : 2;
  }

  String label() {
    int i = java.util.Arrays.asList(Compatibility.profiles()).indexOf(name);
    return i < 0 ? "Balanced" : Compatibility.labels()[i];
  }
}
