package com.eagleport.launcher;

import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.text.Collator;
import java.util.*;
import java.util.concurrent.*;

final class AppCatalog {

  static final class Entry {

    final String id, label;
    final ResolveInfo info;

    Entry(String i, String l, ResolveInfo r) {
      id = i;
      label = l;
      info = r;
    }
  }

  private final PackageManager pm;
  private final String ownPackage;
  private final ExecutorService loader = Executors.newFixedThreadPool(2);
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final LruCache<String, Bitmap> icons = new LruCache<String, Bitmap>(
    4096
  ) {
    @Override
    protected int sizeOf(String k, Bitmap b) {
      return Math.max(1, b.getByteCount() / 1024);
    }
  };
  private volatile boolean closed;

  AppCatalog(Context c) {
    pm = c.getPackageManager();
    ownPackage = c.getPackageName();
  }

  List<Entry> scan() {
    Intent query = new Intent(Intent.ACTION_MAIN).addCategory(
      Intent.CATEGORY_LAUNCHER
    );
    Map<String, Entry> result = new LinkedHashMap<>();
    for (ResolveInfo r : pm.queryIntentActivities(query, 0)) {
      if (
        r.activityInfo == null || ownPackage.equals(r.activityInfo.packageName)
      ) continue;
      String id = new ComponentName(
        r.activityInfo.packageName,
        r.activityInfo.name
      ).flattenToString();
      result.put(id, new Entry(id, r.loadLabel(pm).toString(), r));
    }
    List<Entry> sorted = new ArrayList<>(result.values());
    Collator collator = Collator.getInstance();
    sorted.sort((a, b) -> collator.compare(a.label, b.label));
    return sorted;
  }

  void bind(ImageView target, Entry entry) {
    target.setTag(entry.id);
    Bitmap cached = icons.get(entry.id);
    if (cached != null) {
      target.setImageBitmap(cached);
      return;
    }
    target.setImageDrawable(null);
    WeakReference<ImageView> ref = new WeakReference<>(target);
    if (closed) return;
    loader.execute(() -> {
      Bitmap b = icons.get(entry.id);
      if (b == null) {
        try {
          Drawable drawable = entry.info.loadIcon(pm);
          b = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888);
          int w = Math.max(1, drawable.getIntrinsicWidth()),
            h = Math.max(1, drawable.getIntrinsicHeight());
          float scale = 144f / Math.max(w, h);
          int dw = Math.round(w * scale),
            dh = Math.round(h * scale);
          drawable.setBounds(
            (144 - dw) / 2,
            (144 - dh) / 2,
            (144 + dw) / 2,
            (144 + dh) / 2
          );
          drawable.draw(new Canvas(b));
          icons.put(entry.id, b);
        } catch (RuntimeException | OutOfMemoryError ignored) {
          return;
        }
      }
      Bitmap result = b;
      ui.post(() -> {
        ImageView view = ref.get();
        if (
          !closed && view != null && entry.id.equals(view.getTag())
        ) view.setImageBitmap(result);
      });
    });
  }

  void resize(int kb) {
    icons.resize(kb);
  }

  void clear() {
    icons.evictAll();
  }

  void close() {
    closed = true;
    loader.shutdownNow();
    ui.removeCallbacksAndMessages(null);
    clear();
  }
}
