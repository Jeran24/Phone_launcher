package com.eagleport.launcher;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.function.IntConsumer;

/** Saturation/value coordinates are exactly the same coordinates used by the shaders. */
final class ColorSquare extends View {

  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  final float[] hsv = new float[] { 185, 1, 1 };
  private final IntConsumer change;

  ColorSquare(Context c, int initial, IntConsumer callback) {
    super(c);
    Color.colorToHSV(initial, hsv);
    change = callback;
    setContentDescription("Saturation and brightness color area");
    setFocusable(true);
  }

  int color() {
    return Color.HSVToColor(hsv);
  }

  void hue(float hue) {
    hsv[0] = hue;
    invalidate();
    change.accept(color());
  }

  void color(int color) {
    Color.colorToHSV(color, hsv);
    invalidate();
  }

  @Override
  protected void onDraw(Canvas c) {
    paint.setShader(
      new LinearGradient(
        0,
        0,
        getWidth(),
        0,
        Color.WHITE,
        Color.HSVToColor(new float[] { hsv[0], 1, 1 }),
        Shader.TileMode.CLAMP
      )
    );
    c.drawRect(0, 0, getWidth(), getHeight(), paint);
    paint.setShader(
      new LinearGradient(
        0,
        0,
        0,
        getHeight(),
        Color.TRANSPARENT,
        Color.BLACK,
        Shader.TileMode.CLAMP
      )
    );
    c.drawRect(0, 0, getWidth(), getHeight(), paint);
    paint.setShader(null);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(3);
    paint.setColor(Color.WHITE);
    c.drawCircle(hsv[1] * getWidth(), (1 - hsv[2]) * getHeight(), 9, paint);
    paint.setStyle(Paint.Style.FILL);
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    if (
      e.getActionMasked() == MotionEvent.ACTION_DOWN ||
      e.getActionMasked() == MotionEvent.ACTION_MOVE
    ) {
      getParent().requestDisallowInterceptTouchEvent(true);
      hsv[1] = Math.max(0, Math.min(1, e.getX() / Math.max(1, getWidth())));
      hsv[2] =
        1 - Math.max(0, Math.min(1, e.getY() / Math.max(1, getHeight())));
      invalidate();
      change.accept(color());
      return true;
    }
    if (e.getActionMasked() == MotionEvent.ACTION_UP) {
      performClick();
      return true;
    }
    return true;
  }

  @Override
  public boolean performClick() {
    super.performClick();
    return true;
  }
}
