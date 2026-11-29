package com.eagleport.launcher;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

final class UpdateChecker {

  static final String RELEASES = "https://github.com/Jeran24/Releases/releases";

  static final class Release {

    final String version, notes, url;

    Release(String v, String n, String u) {
      version = v;
      notes = n;
      url = u;
    }
  }

  static Release latest() throws IOException {
    HttpURLConnection connection = (HttpURLConnection) new URL(
      "https://api.github.com/repos/Jeran24/Releases/releases/latest"
    ).openConnection();
    connection.setConnectTimeout(12000);
    connection.setReadTimeout(12000);
    connection.setRequestProperty("Accept", "application/vnd.github+json");
    connection.setRequestProperty("User-Agent", "EaglePort-Android/1.1");
    try {
      int code = connection.getResponseCode();
      if (code == 404) return null;
      if (code != 200) throw new IOException("GitHub returned HTTP " + code);
      try (
        InputStream in = connection.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream()
      ) {
        byte[] buf = new byte[4096];
        int count;
        while ((count = in.read(buf)) != -1) {
          out.write(buf, 0, count);
          if (out.size() > 1024 * 1024) throw new IOException(
            "Release response too large"
          );
        }
        JSONObject json = new JSONObject(
          out.toString(StandardCharsets.UTF_8.name())
        );
        String tag = json.optString("tag_name", "");
        String url = json.optString("html_url", RELEASES);
        if (!url.startsWith(RELEASES + "/")) url = RELEASES;
        return new Release(
          tag,
          json.optString("body", "No release notes supplied."),
          url
        );
      } catch (org.json.JSONException e) {
        throw new IOException("Invalid release metadata", e);
      }
    } finally {
      connection.disconnect();
    }
  }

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
