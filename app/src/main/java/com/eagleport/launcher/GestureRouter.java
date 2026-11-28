package com.eagleport.launcher;

/** Pure gesture policy. Distances are density-independent pixels. */
final class GestureRouter {
  static String resolve(
      String page, float dx, float dy, int zone, boolean blocked, long elapsed, float threshold) {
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
      boolean verticalScrolling) {
    if (elapsed > 650 || elapsed < 0) return null;
    if (zone >= 0) {
      if (dy < -26 && -dy > Math.abs(dx) * 1.35f)
        return new String[] {"back", "home", "recents"}[Math.min(zone, 2)];
      return null;
    }
    if (blocked) return null;
    if (Math.abs(dx) > threshold && Math.abs(dx) > Math.abs(dy) * 1.5f)
      return dx > 0 ? "control" : "health";
    if (page.equals("home") && !verticalScrolling && dy < -threshold && -dy > Math.abs(dx) * 1.5f)
      return "library";
    return null;
  }
}
