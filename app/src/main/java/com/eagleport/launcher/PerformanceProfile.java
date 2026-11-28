package com.eagleport.launcher;

import android.app.ActivityManager;
import android.content.Context;

final class PerformanceProfile {
  final String name;
  final boolean lite;
  private final Prefs prefs;

  PerformanceProfile(Context context, Prefs p) {
    prefs = p;
    ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
    String selected = p.str("performance", "balanced");
    boolean constrained = manager != null && manager.isLowRamDevice();
    if (manager != null) {
      ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
      manager.getMemoryInfo(memory);
      constrained |= memory.lowMemory;
    }
    name = p.bool("adaptive", true) && constrained ? "lite" : selected;
    lite = name.equals("lite");
  }

  boolean feature(String key) {
    if (key.equals("widgets")) return prefs.bool("feature_widgets", true);
    if (name.equals("custom")) return prefs.bool("feature_" + key, !key.equals("blur"));
    if (key.equals("blur")) return name.equals("rich");
    if (key.equals("animations") || key.equals("recent_animations") || key.equals("background"))
      return !lite && prefs.bool("feature_" + key, true);
    if (key.equals("high_quality")) return name.equals("rich");
    return true;
  }

  int cacheKb() {
    return lite ? 1024 : name.equals("rich") ? 8192 : 4096;
  }

  int wallpaperEdge() {
    return feature("high_quality") ? 1920 : lite ? 720 : 1280;
  }

  String label() {
    return Character.toUpperCase(name.charAt(0)) + name.substring(1) + " Mode";
  }
}
