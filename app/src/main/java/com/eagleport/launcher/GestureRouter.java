package com.eagleport.launcher;

/** Page-specific direction policy; zone 3 is the launcher top edge. */
final class GestureRouter {

  static String resolve(
    String page,
    float dx,
    float dy,
    int zone,
    boolean blocked,
    long elapsed,
    float threshold
  ) {
    return resolve(page, dx, dy, zone, blocked, elapsed, threshold, false);
  }

  static String resolve(
    String page,
    float dx,
    float dy,
    int zone,
    boolean blocked,
    long elapsed,
    float threshold,
    boolean verticalScrolling
  ) {
    if (elapsed < 0 || elapsed > 10000) return null;
    if (zone >= 0 && zone < 3) {
      if (dy < -26 && -dy > Math.abs(dx) * 1.35f) return new String[] {
        "back",
        "home",
        "recents",
      }[zone];
      return null;
    }
    if (blocked) return null;
    if (
      page.equals("home") &&
      zone == 3 &&
      dy > threshold &&
      dy > Math.abs(dx) * 1.5f
    ) return "control";
    if (Math.abs(dx) > threshold && Math.abs(dx) > Math.abs(dy) * 1.5f) {
      if (page.equals("home")) return dx > 0 ? "control" : "health";
      if (
        dx > 0 &&
        (page.equals("health") ||
          page.equals("notifications") ||
          page.equals("library"))
      ) return "control";
      if (dx > 0 && page.startsWith("settings")) return "back";
      return null;
    }
    if (
      page.equals("home") && dy < -threshold && -dy > Math.abs(dx) * 1.5f
    ) return "library";
    return null;
  }
}
