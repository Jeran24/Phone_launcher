package com.eagleport.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.*;

final class WallpaperStore {

  private final Context context;
  private final AtomicFile file;

  WallpaperStore(Context c) {
    context = c;
    file = new AtomicFile(new File(c.getFilesDir(), "wallpaper-v1.webp"));
  }

  Bitmap load() {
    return load(1280);
  }

  Bitmap load(int edge) {
    try {
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      try (InputStream s = file.openRead()) {
        BitmapFactory.decodeStream(s, null, o);
      }
      o.inSampleSize = 1;
      while (
          Math.max(o.outWidth / o.inSampleSize, o.outHeight / o.inSampleSize) >
          edge
        )
        o.inSampleSize *= 2;
      o.inJustDecodeBounds = false;
      try (InputStream s = file.openRead()) {
        return BitmapFactory.decodeStream(s, null, o);
      }
    } catch (IOException | RuntimeException | OutOfMemoryError e) {
      return null;
    }
  }

  void importImage(Uri uri) throws IOException {
    BitmapFactory.Options o = new BitmapFactory.Options();
    o.inJustDecodeBounds = true;
    try (InputStream s = context.getContentResolver().openInputStream(uri)) {
      BitmapFactory.decodeStream(s, null, o);
    }
    if (o.outWidth <= 0 || o.outHeight <= 0) throw new IOException(
      "Not a supported image"
    );
    int sample = 1;
    while (Math.max(o.outWidth / sample, o.outHeight / sample) > 1920)
      sample *= 2;
    o.inSampleSize = sample;
    o.inJustDecodeBounds = false;
    o.inPreferredConfig = Bitmap.Config.ARGB_8888;
    Bitmap original;
    try (InputStream s = context.getContentResolver().openInputStream(uri)) {
      original = BitmapFactory.decodeStream(s, null, o);
    }
    if (original == null) throw new IOException("Image could not be decoded");
    // Camera photos can carry their orientation in EXIF rather than pixel order.
    Matrix orientation = new Matrix();
    try (InputStream s = context.getContentResolver().openInputStream(uri)) {
      if (s != null) {
        int value = new ExifInterface(s).getAttributeInt(
          ExifInterface.TAG_ORIENTATION,
          ExifInterface.ORIENTATION_NORMAL
        );
        switch (value) {
          case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
            orientation.setScale(-1, 1);
            break;
          case ExifInterface.ORIENTATION_ROTATE_180:
            orientation.setRotate(180);
            break;
          case ExifInterface.ORIENTATION_FLIP_VERTICAL:
            orientation.setScale(1, -1);
            break;
          case ExifInterface.ORIENTATION_TRANSPOSE:
            orientation.setRotate(90);
            orientation.postScale(-1, 1);
            break;
          case ExifInterface.ORIENTATION_ROTATE_90:
            orientation.setRotate(90);
            break;
          case ExifInterface.ORIENTATION_TRANSVERSE:
            orientation.setRotate(-90);
            orientation.postScale(-1, 1);
            break;
          case ExifInterface.ORIENTATION_ROTATE_270:
            orientation.setRotate(-90);
            break;
          default:
            break;
        }
      }
    } catch (IOException ignored) {
      // Formats without EXIF keep the decoder's pixel orientation.
    }
    if (!orientation.isIdentity()) {
      Bitmap rotated = Bitmap.createBitmap(
        original,
        0,
        0,
        original.getWidth(),
        original.getHeight(),
        orientation,
        true
      );
      if (rotated != original) {
        original.recycle();
        original = rotated;
      }
    }
    float scale = Math.min(
      1f,
      Math.min(1920f / original.getWidth(), 1920f / original.getHeight())
    );
    Bitmap resized = Bitmap.createScaledBitmap(
      original,
      Math.max(1, Math.round(original.getWidth() * scale)),
      Math.max(1, Math.round(original.getHeight() * scale)),
      true
    );
    FileOutputStream out = null;
    try {
      out = file.startWrite();
      if (
        !resized.compress(Bitmap.CompressFormat.WEBP, 85, out)
      ) throw new IOException("Image could not be saved");
      file.finishWrite(out);
    } catch (IOException | RuntimeException | OutOfMemoryError e) {
      if (out != null) file.failWrite(out);
      throw e;
    } finally {
      if (resized != original) resized.recycle();
      original.recycle();
    }
  }
}
