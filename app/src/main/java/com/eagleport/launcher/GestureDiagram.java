package com.eagleport.launcher;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Native instructional illustration, separate from the interactive launcher. */
final class GestureDiagram extends View {

  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final String direction;
  private final boolean bottom;
  private final int accent, zone;

  GestureDiagram(Context context, String arrow, boolean bottom, int accent) {
    this(context, arrow, bottom, accent, 1);
  }

  GestureDiagram(
    Context context,
    String arrow,
    boolean bottom,
    int accent,
    int zone
  ) {
    super(context);
    direction = arrow;
    this.bottom = bottom;
    this.accent = accent;
    this.zone = zone;
    setContentDescription(
      (bottom
        ? "Bottom " + new String[] { "left", "center", "right" }[zone]
        : "Main screen") +
        " swipe " +
        arrow
    );
  }

  @Override
  protected void onDraw(Canvas c) {
    float h = getHeight(),
      w = Math.min(getWidth() * .65f, h * .62f),
      x = (getWidth() - w) / 2;
    RectF phone = new RectF(x, 3, x + w, h - 3);
    paint.setStyle(Paint.Style.FILL);
    paint.setColor(0xff053456);
    c.drawRoundRect(phone, 16, 16, paint);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(2);
    paint.setColor(Glass.alpha(accent, 160));
    c.drawRoundRect(phone, 16, 16, paint);
    paint.setStyle(Paint.Style.FILL);
    paint.setColor(Glass.alpha(accent, 70));
    for (int i = 0; i < 6; i++) {
      float px = x + w * .18f + (i % 3) * w * .24f,
        py = h * .19f + (i / 3) * h * .17f;
      c.drawRoundRect(
        new RectF(px, py, px + w * .16f, py + h * .11f),
        4,
        4,
        paint
      );
    }
    paint.setColor(Color.WHITE);
    c.drawRoundRect(
      new RectF(x + w * .32f, h - 14, x + w * .68f, h - 10),
      3,
      3,
      paint
    );
    paint.setTextAlign(Paint.Align.CENTER);
    paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
    paint.setTextSize(h * .34f);
    paint.setColor(accent);
    float ax = bottom ? x + w * (.19f + .31f * zone) : getWidth() / 2f;
    c.drawText(direction, ax, bottom ? h * .87f : h * .76f, paint);
    paint.setColor(Color.WHITE);
    c.drawCircle(ax, bottom ? h * .84f : h * .73f, h * .035f, paint);
  }
}
