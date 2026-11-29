package com.eagleport.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;

final class Prefs {
  // Keep this file and existing keys stable for compatible in-place upgrades.
  private final SharedPreferences p;

  Prefs(Context c) {
    p = c.getSharedPreferences("eagleport_settings", Context.MODE_PRIVATE);
    if (p.getInt("schema", 0) < 3) {
      SharedPreferences.Editor e=p.edit().putInt("schema",3);
      if(p.contains("performance")) e.putString("performance",Compatibility.normalize(p.getString("performance","auto")));
      java.util.List<String> home=list("home_apps");
      if(home.size()>9){e.putString("home_apps_archive",new JSONArray(home).toString()); e.putString("home_apps",new JSONArray(home.subList(0,9)).toString());}
      e.apply();
    }
  }

  String str(String k, String d) {
    return p.getString(k, d);
  }

  boolean bool(String k, boolean d) {
    return p.getBoolean(k, d);
  }

  int num(String k, int d) {
    return p.getInt(k, d);
  }

  void put(String k, String v) {
    p.edit().putString(k, v).apply();
  }

  void put(String k, boolean v) {
    p.edit().putBoolean(k, v).apply();
  }

  void put(String k, int v) {
    p.edit().putInt(k, v).apply();
  }

  boolean has(String k) {
    return p.contains(k);
  }

  List<String> list(String k) {
    List<String> result = new ArrayList<>();
    try {
      JSONArray a = new JSONArray(str(k, "[]"));
      for (int i = 0; i < a.length(); i++) {
        String v = a.optString(i);
        if (!v.isEmpty() && !result.contains(v)) result.add(v);
      }
    } catch (Exception ignored) {
    }
    return result;
  }

  void list(String k, List<String> v) {
    p.edit().putString(k, new JSONArray(v).toString()).apply();
  }

  void safeMode() {
    p.edit()
        .putString("performance", "lite")
        .putBoolean("custom_wall", false)
        .putString("theme", "ocean")
        .putInt("accent", 0)
        .putBoolean("feature_blur", false)
        .apply();
  }

  void resetAppearance() {
    SharedPreferences.Editor e = p.edit();
    for (String key :
        new String[] {
          "theme",
          "accent",
          "light",
          "glass_alpha",
          "glass_border",
          "show_logo",
          "wall_opacity",
          "wall_tint",
          "wall_fit",
          "custom_wall",
          "icon_size",
          "home_icon",
          "library_icon",
          "dock_icon",
          "label_size",
          "columns",
          "layout",
          "indicator_size"
        }) e.remove(key);
    e.apply();
  }
}
