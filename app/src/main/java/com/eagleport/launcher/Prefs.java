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
      SharedPreferences.Editor e = p.edit().putInt("schema", 3);
      if (p.contains("performance")) e.putString(
        "performance",
        Compatibility.normalize(p.getString("performance", "auto"))
      );
      java.util.List<String> home = list("home_apps");
      if (home.size() > 9) {
        e.putString("home_apps_archive", new JSONArray(home).toString());
        e.putString("home_apps", new JSONArray(home.subList(0, 9)).toString());
      }
      e.apply();
    }
  }

  String str(String k, String d) {
    try {
      return p.getString(k, d);
    } catch (ClassCastException e) {
      return d;
    }
  }

  boolean bool(String k, boolean d) {
    try {
      return p.getBoolean(k, d);
    } catch (ClassCastException e) {
      return d;
    }
  }

  int num(String k, int d) {
    try {
      return p.getInt(k, d);
    } catch (ClassCastException e) {
      return d;
    }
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
    } catch (Exception ignored) {}
    return result;
  }

  void list(String k, List<String> v) {
    p.edit().putString(k, new JSONArray(v).toString()).apply();
  }

  String backup() throws org.json.JSONException {
    org.json.JSONObject values = new org.json.JSONObject();
    for (java.util.Map.Entry<String, ?> item : p.getAll().entrySet())
      if (
        !item.getKey().startsWith("update_") &&
        !item.getKey().equals("startup_pending")
      ) values.put(item.getKey(), item.getValue());
    return new org.json.JSONObject()
      .put("applicationId", "com.eagleport.launcher")
      .put("schema", 3)
      .put("settings", values)
      .toString(2);
  }

  void restore(String json) throws org.json.JSONException {
    org.json.JSONObject root = new org.json.JSONObject(json);
    if (
      !"com.eagleport.launcher".equals(root.optString("applicationId"))
    ) throw new org.json.JSONException("Backup belongs to another application");
    org.json.JSONObject values = root.getJSONObject("settings");
    SharedPreferences.Editor e = p.edit();
    for (java.util.Iterator<String> it = values.keys(); it.hasNext(); ) {
      String key = it.next();
      if (
        key.length() > 80 ||
        key.startsWith("update_") ||
        key.equals("startup_pending") ||
        key.equals("schema")
      ) continue;
      Object value = values.get(key);
      Object existing = p.getAll().get(key);
      if (
        existing != null && !existing.getClass().equals(value.getClass())
      ) continue;
      if (
        existing == null &&
        !(
          value instanceof String ||
          value instanceof Boolean ||
          value instanceof Integer
        )
      ) continue;
      if (value instanceof Boolean) e.putBoolean(key, (Boolean) value);
      else if (value instanceof Integer) {
        int n = (Integer) value;
        if (!key.equals("accent") && (n < 0 || n > 16384)) continue;
        if (key.equals("control_columns")) n = Math.max(2, Math.min(4, n));
        if (key.equals("columns")) n = Math.max(2, Math.min(8, n));
        e.putInt(key, n);
      } else if (value instanceof String) e.putString(key, (String) value);
    }
    e.putInt("schema", 2).apply();
    new PrefsHolder(this).migrate();
  }

  private static final class PrefsHolder {

    final Prefs prefs;

    PrefsHolder(Prefs p) {
      prefs = p;
    }

    void migrate() {
      java.util.List<String> home = prefs.list("home_apps");
      if (home.size() > 9) {
        prefs.list("home_apps_archive", home);
        prefs.list("home_apps", home.subList(0, 9));
      }
      prefs.put(
        "performance",
        Compatibility.normalize(prefs.str("performance", "auto"))
      );
      prefs.put("schema", 3);
    }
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
    for (String key : new String[] {
      "theme",
      "accent",
      "light",
      "glass_alpha",
      "glass_border",
      "glass_quality",
      "gradient_quality",
      "shadow_quality",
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
      "indicator_size",
    })
      e.remove(key);
    e.apply();
  }
}
