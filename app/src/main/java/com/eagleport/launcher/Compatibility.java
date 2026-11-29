package com.eagleport.launcher;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;

/** Central capability snapshot. Never identifies a device by brand or model. */
final class Compatibility {

  final long totalRam, availableRam;
  final boolean lowRam, pressure, batterySaver, blur, thermalLimited;
  final int processors, density, width, height;

  Compatibility(Context c) {
    ActivityManager am = (ActivityManager) c.getSystemService(
      Context.ACTIVITY_SERVICE
    );
    ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
    if (am != null) am.getMemoryInfo(m);
    totalRam = m.totalMem;
    availableRam = m.availMem;
    pressure = m.lowMemory;
    lowRam = am != null && am.isLowRamDevice();
    PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
    batterySaver = pm != null && pm.isPowerSaveMode();
    thermalLimited =
      Build.VERSION.SDK_INT >= 29 &&
      pm != null &&
      pm.getCurrentThermalStatus() >= PowerManager.THERMAL_STATUS_MODERATE;
    processors = Runtime.getRuntime().availableProcessors();
    android.util.DisplayMetrics d = c.getResources().getDisplayMetrics();
    density = d.densityDpi;
    width = d.widthPixels;
    height = d.heightPixels;
    blur = Build.VERSION.SDK_INT >= 31 && !lowRam;
  }

  static boolean resolves(Context c, Intent i) {
    return i.resolveActivity(c.getPackageManager()) != null;
  }

  static String[] profiles() {
    return new String[] {
      "auto",
      "performance",
      "battery",
      "balanced",
      "quality",
      "custom",
    };
  }

  static String[] labels() {
    return new String[] {
      "Automatic Optimization",
      "Maximum Performance",
      "Battery Saver",
      "Balanced",
      "Maximum Visual Quality",
      "Custom",
    };
  }

  static String normalize(String v) {
    return v.equals("lite") ? "performance" : v.equals("rich") ? "quality" : v;
  }
}
