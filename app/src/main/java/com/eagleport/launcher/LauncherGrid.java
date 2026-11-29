package com.eagleport.launcher;

import android.content.Context;
import android.view.*;
import android.widget.*;

/** Measured single-screen grid; honeycomb reserves a half-column on staggered rows. */
final class LauncherGrid extends ViewGroup {

  private final boolean honey;
  private final int desired, labelSp, spacing;
  private int columns, cellWidth, rowStep, cellHeight;

  LauncherGrid(Context c, boolean h, int icon, int label, int gap) {
    super(c);
    honey = h;
    desired = icon;
    labelSp = label;
    spacing = gap;
  }

  @Override
  protected void onMeasure(int w, int h) {
    int width = MeasureSpec.getSize(w),
      height = MeasureSpec.getSize(h),
      n = getChildCount();
    columns = Math.min(3, Math.max(1, n));
    int rows = (n + columns - 1) / columns;
    cellWidth = (int) (width / (columns + (honey && rows > 1 ? .5f : 0)));
    if (honey && rows > 0) cellWidth = Math.min(
      cellWidth,
      (int) (height / (rows * .866f))
    );
    rowStep =
      rows == 0
        ? height
        : Math.min(height / rows, (int) (cellWidth * (honey ? .866f : 1.18f)));
    cellHeight = rowStep;
    float density = getResources().getDisplayMetrics().density,
      scaled = getResources().getDisplayMetrics().scaledDensity;
    float effectiveLabel = Math.max(
      10,
      Math.min(labelSp, (cellHeight - 28 * density) / (1.4f * scaled))
    );
    int labelPixels = (int) Math.ceil(
      effectiveLabel * scaled * 1.4f + 2 * density
    );
    int icon = Math.max(
      (int) (24 * density),
      Math.min(
        (int) (desired * density),
        Math.min(
          cellWidth - spacing,
          (int) (cellHeight - labelPixels - 4 * density)
        )
      )
    );
    for (int i = 0; i < n; i++) {
      LinearLayout cell = (LinearLayout) getChildAt(i);
      TextView label = (TextView) cell.getChildAt(1);
      label.setTextSize(effectiveLabel);
      label.setMaxLines(1);
      label.setMinHeight(0);
      View image = cell.getChildAt(0);
      image.getLayoutParams().width = icon;
      image.getLayoutParams().height = icon;
      cell.setPadding(0, 0, 0, 0);
      cell.setMinimumHeight(0);
      cell.measure(
        MeasureSpec.makeMeasureSpec(cellWidth, MeasureSpec.EXACTLY),
        MeasureSpec.makeMeasureSpec(cellHeight, MeasureSpec.EXACTLY)
      );
    }
    setMeasuredDimension(width, height);
  }

  @Override
  protected void onLayout(boolean changed, int l, int t, int r, int b) {
    int rows = (getChildCount() + columns - 1) / columns,
      top = Math.max(0, (getHeight() - rows * rowStep) / 2);
    for (int i = 0; i < getChildCount(); i++) {
      int row = i / columns,
        col = i % columns,
        x =
          Math.max(
            0,
            (int) ((getWidth() -
              cellWidth * (columns + (honey && rows > 1 ? .5f : 0))) /
              2)
          ) +
          col * cellWidth +
          (honey && row % 2 == 1 ? cellWidth / 2 : 0),
        y = top + row * rowStep;
      getChildAt(i).layout(x, y, x + cellWidth, y + cellHeight);
    }
  }
}
