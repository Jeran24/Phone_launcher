package com.eagleport.launcher;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;

/** Keeps apps and the dock usable before allocating optional widget space. */
final class HomeLayout extends LinearLayout {

  private final List<View> widgets = new ArrayList<>();
  private LauncherGrid grid;
  private int count,
    lastWidth = -1,
    lastHeight = -1;

  HomeLayout(Context context) {
    super(context);
    setOrientation(VERTICAL);
  }

  void optionalWidget(View widget) {
    widgets.add(0, widget);
  }

  void applicationGrid(LauncherGrid view, int apps) {
    grid = view;
    count = apps;
  }

  @Override
  protected void onMeasure(int width, int height) {
    if (width != lastWidth || height != lastHeight) {
      for (View widget : widgets) widget.setVisibility(VISIBLE);
      lastWidth = width;
      lastHeight = height;
    }
    super.onMeasure(width, height);
    if (grid == null || count == 0) return;
    float density = getResources().getDisplayMetrics().density;
    float scaled = getResources().getDisplayMetrics().scaledDensity;
    int rows = (Math.min(9, count) + 2) / 3;
    int minimum = (int) Math.ceil(
      rows * Math.max(48 * density, 28 * density + 14 * scaled)
    );
    for (View widget : widgets) {
      if (grid.getMeasuredHeight() >= minimum) break;
      if (widget.getVisibility() != GONE) {
        widget.setVisibility(GONE);
        super.onMeasure(width, height);
      }
    }
  }
}
