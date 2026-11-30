package com.eagleport.launcher;

/** Version comparison; network metadata lives in UpdateRepository. */
final class UpdateChecker {

  static boolean newer(String available, String installed) {
    try {
      String[] a = available.replaceFirst("^[vV]", "").split("[.\\-+]");
      String[] b = installed.replaceFirst("^[vV]", "").split("[.\\-+]");
      for (int i = 0; i < 3; i++) {
        int x = i < a.length ? Integer.parseInt(a[i]) : 0,
          y = i < b.length ? Integer.parseInt(b[i]) : 0;
        if (x != y) return x > y;
      }
    } catch (NumberFormatException ignored) {}
    return false;
  }
}
