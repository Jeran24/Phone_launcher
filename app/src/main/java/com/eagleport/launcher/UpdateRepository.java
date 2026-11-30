package com.eagleport.launcher;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** Optional metadata only. The browser and Android own downloads and installation. */
final class UpdateRepository {

  static final String PAGE =
    "https://github.com/Jeran24/Releases/tree/main/Android-releases";

  static byte[] request(String url, int limit) throws Exception {
    if (!url.startsWith("https://")) throw new IOException("HTTPS is required");
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(15000);
    c.setReadTimeout(20000);
    c.setRequestProperty("User-Agent", "EaglePort/2.0.2");
    try {
      if (c.getResponseCode() != 200) throw new IOException(
        "HTTP " + c.getResponseCode()
      );
      try (
        InputStream in = c.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream()
      ) {
        byte[] buffer = new byte[8192];
        int count;
        while ((count = in.read(buffer)) != -1) {
          if (out.size() + count > limit) throw new IOException(
            "Response exceeds size limit"
          );
          out.write(buffer, 0, count);
        }
        return out.toByteArray();
      }
    } finally {
      c.disconnect();
    }
  }

  static synchronized String check(Context context) throws Exception {
    JSONArray files = new JSONArray(
      new String(
        request(
          "https://api.github.com/repos/Jeran24/Releases/contents/Android-releases",
          1024 * 1024
        ),
        StandardCharsets.UTF_8
      )
    );
    StringBuilder result = new StringBuilder("Installed: ");
    result.append(
      context
        .getPackageManager()
        .getPackageInfo(context.getPackageName(), 0)
        .versionName
    );
    result.append("\nOfficial download filenames:\n");
    int found = 0;
    for (int i = 0; i < files.length(); i++) {
      JSONObject file = files.getJSONObject(i);
      String name = file.optString("name");
      if (file.optString("type").equals("file") && name.endsWith(".apk")) {
        result.append("• ").append(name).append("\n");
        found++;
      }
    }
    if (found == 0) result.append("No APK files listed.\n");
    result.append(
      "\nCheck the release notes and SHA-256 before downloading. A filename alone does not establish an APK's version or signing identity. Your browser downloads the file; Android requests installation approval."
    );
    return result.toString();
  }
}
