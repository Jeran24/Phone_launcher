package com.eagleport.launcher;

import android.content.*;
import android.content.pm.*;
import android.os.Build;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

/** The official repository distributes APKs as files, not GitHub Releases. */
final class UpdateRepository {

  static final String PAGE =
    "https://github.com/Jeran24/Releases/tree/main/Android-releases";

  interface Progress {
    void changed(int percent);
  }

  static byte[] request(String url, int limit) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(15000);
    c.setReadTimeout(20000);
    c.setRequestProperty("User-Agent", "EaglePort/2.0.1_Pro");
    try {
      if (c.getResponseCode() != 200) throw new IOException(
        "HTTP " + c.getResponseCode()
      );
      try (
        InputStream in = c.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream()
      ) {
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) != -1) {
          out.write(b, 0, n);
          if (out.size() > limit) throw new IOException(
            "Response exceeds size limit"
          );
        }
        return out.toByteArray();
      }
    } finally {
      c.disconnect();
    }
  }

  static synchronized String check(
    Context context,
    Progress progress
  ) throws Exception {
    JSONArray files = new JSONArray(
      new String(
        request(
          "https://api.github.com/repos/Jeran24/Releases/contents/Android-releases",
          1024 * 1024
        ),
        java.nio.charset.StandardCharsets.UTF_8
      )
    );
    JSONObject apk = null;
    for (int i = 0; i < files.length(); i++) {
      JSONObject f = files.getJSONObject(i);
      if (f.optString("name").equalsIgnoreCase("EaglePortOs.apk")) {
        apk = f;
        break;
      }
    }
    if (
      apk == null
    ) return "The official repository has no EaglePortOs.apk distribution file.";
    String url = apk.getString("download_url");
    if (
      !url.startsWith("https://raw.githubusercontent.com/Jeran24/Releases/")
    ) throw new IOException("Unexpected APK source");
    String sha = apk.getString("sha");
    File target = new File(context.getCacheDir(), "official-update.apk");
    Prefs prefs = new Prefs(context);
    if (!target.exists() || !sha.equals(prefs.str("update_blob", ""))) {
      int size = apk.optInt("size");
      if (size <= 0 || size > 64 * 1024 * 1024) throw new IOException(
        "Unsupported APK size"
      );
      File temp = new File(context.getCacheDir(), "update.part");
      HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
      c.setConnectTimeout(15000);
      c.setReadTimeout(20000);
      try {
        if (c.getResponseCode() != 200) throw new IOException(
          "Download HTTP " + c.getResponseCode()
        );
        try (
          InputStream in = c.getInputStream();
          FileOutputStream out = new FileOutputStream(temp)
        ) {
          byte[] b = new byte[16384];
          int count,
            total = 0,
            last = -1;
          while ((count = in.read(b)) != -1) {
            total += count;
            if (total > size) throw new IOException("APK size changed");
            out.write(b, 0, count);
            int percent = (total * 100) / size;
            if (progress != null && percent / 5 != last / 5) {
              last = percent;
              progress.changed(percent);
            }
          }
          if (total != size) throw new IOException("Incomplete APK download");
        }
      } finally {
        c.disconnect();
      }
      MessageDigest digest = MessageDigest.getInstance("SHA-1");
      digest.update(
        ("blob " + temp.length() + "\0").getBytes(
          java.nio.charset.StandardCharsets.UTF_8
        )
      );
      try (InputStream in = new FileInputStream(temp)) {
        byte[] b = new byte[16384];
        int n;
        while ((n = in.read(b)) != -1) digest.update(b, 0, n);
      }
      StringBuilder actual = new StringBuilder();
      for (byte b : digest.digest())
        actual.append(String.format(java.util.Locale.US, "%02x", b & 255));
      if (!sha.equals(actual.toString())) {
        temp.delete();
        throw new IOException("Repository APK integrity check failed");
      }
      if (target.exists() && !target.delete()) throw new IOException(
        "Cannot replace cached APK"
      );
      if (!temp.renameTo(target)) throw new IOException(
        "Cannot save verified download"
      );
      prefs.put("update_blob", sha);
    }
    return inspect(context, target);
  }

  @SuppressWarnings("deprecation")
  static String inspect(Context context, File apk) throws Exception {
    PackageManager pm = context.getPackageManager();
    int flags =
      Build.VERSION.SDK_INT >= 28
        ? PackageManager.GET_SIGNING_CERTIFICATES
        : PackageManager.GET_SIGNATURES;
    PackageInfo remote = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags),
      local = pm.getPackageInfo(context.getPackageName(), flags);
    if (
      remote == null || !context.getPackageName().equals(remote.packageName)
    ) throw new IOException(
      "Downloaded file is not a compatible EaglePort package"
    );
    long offered =
        Build.VERSION.SDK_INT >= 28
          ? remote.getLongVersionCode()
          : remote.versionCode,
      installed =
        Build.VERSION.SDK_INT >= 28
          ? local.getLongVersionCode()
          : local.versionCode;
    Prefs p = new Prefs(context);
    p.put("update_installable", false);
    String info =
      "Installed: " +
      local.versionName +
      " (" +
      installed +
      ")\nOfficial APK: " +
      remote.versionName +
      " (" +
      offered +
      ")\n";
    if (offered <= installed) return (
      info + "No newer version code is available."
    );
    android.content.pm.Signature[] old =
        Build.VERSION.SDK_INT >= 28
          ? local.signingInfo.getApkContentsSigners()
          : local.signatures,
      newer =
        Build.VERSION.SDK_INT >= 28
          ? remote.signingInfo.getApkContentsSigners()
          : remote.signatures;
    if (old == null || newer == null || old.length != newer.length) return (
      info +
      "Signing identity differs. A compatible update cannot be offered. Keep the original installation and contact the release owner."
    );
    Set<String> a = new HashSet<>(),
      b = new HashSet<>();
    for (android.content.pm.Signature x : old) a.add(x.toCharsString());
    for (android.content.pm.Signature x : newer) b.add(x.toCharsString());
    if (!a.equals(b)) return (
      info +
      "Signing certificate mismatch. This APK cannot update this installation without the original compatible signing key. No uninstall is requested."
    );
    if (remote.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT) return (
      info + "The official APK requires a newer Android version."
    );
    p.put("update_installable", true);
    return (
      info +
      "A compatible update is ready. Android will verify the signature and request installation approval."
    );
  }
}
