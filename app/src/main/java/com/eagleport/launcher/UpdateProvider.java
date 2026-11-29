package com.eagleport.launcher;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;

/** Grants the system installer read-only access to exactly one verified cache file. */
public final class UpdateProvider extends ContentProvider {

  public boolean onCreate() {
    return true;
  }

  public String getType(Uri uri) {
    return "application/vnd.android.package-archive";
  }

  public ParcelFileDescriptor openFile(
    Uri uri,
    String mode
  ) throws FileNotFoundException {
    if (
      !"/official-update.apk".equals(uri.getPath()) || !"r".equals(mode)
    ) throw new FileNotFoundException();
    return ParcelFileDescriptor.open(
      new File(getContext().getCacheDir(), "official-update.apk"),
      ParcelFileDescriptor.MODE_READ_ONLY
    );
  }

  public Cursor query(
    Uri uri,
    String[] projection,
    String selection,
    String[] args,
    String sort
  ) {
    android.database.MatrixCursor c = new android.database.MatrixCursor(
      new String[] { "_display_name", "_size" }
    );
    File f = new File(getContext().getCacheDir(), "official-update.apk");
    c.addRow(new Object[] { "EaglePort-update.apk", f.length() });
    return c;
  }

  public Uri insert(Uri u, ContentValues v) {
    throw new UnsupportedOperationException();
  }

  public int delete(Uri u, String s, String[] a) {
    throw new UnsupportedOperationException();
  }

  public int update(Uri u, ContentValues v, String s, String[] a) {
    throw new UnsupportedOperationException();
  }
}
