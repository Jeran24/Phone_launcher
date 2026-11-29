package com.eagleport.launcher;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;

final class Glass {

  static int blend(int a, int b, float t) {
    return Color.rgb(
      (int) (Color.red(a) * (1 - t) + Color.red(b) * t),
      (int) (Color.green(a) * (1 - t) + Color.green(b) * t),
      (int) (Color.blue(a) * (1 - t) + Color.blue(b) * t)
    );
  }

  static int alpha(int c, int a) {
    return (c & 0xffffff) | (Math.max(0, Math.min(255, a)) << 24);
  }

  static Drawable panel(int base, int accent, float radius, boolean lite) {
    return panel(base, accent, radius, lite ? 100 : 72, 62, true);
  }

  static Drawable panel(
    int base,
    int accent,
    float radius,
    int opacity,
    int border,
    boolean effects
  ) {
    return new Panel(base, accent, radius, opacity, border, effects);
  }

  /** Lightweight layered gradients produce the reference's bright glass rim. */
  static final class Panel extends Drawable {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int base, accent, opacity, border;
    private final float radius;
    private final boolean effects;

    Panel(
      int base,
      int accent,
      float radius,
      int opacity,
      int border,
      boolean effects
    ) {
      this.base = base;
      this.accent = accent;
      this.radius = radius;
      this.opacity = opacity;
      this.border = border;
      this.effects = effects;
    }

    private final RectF bounds = new RectF();
    private final Path clip = new Path();
    private Shader fill, line, shine, corner, glow;

    @Override
    protected void onBoundsChange(Rect r) {
      bounds.set(r);
      bounds.inset(1, 1);
      float w = bounds.width();
      if (w <= 0 || bounds.height() <= 0) return;
      clip.reset();
      clip.addRoundRect(bounds, radius, radius, Path.Direction.CW);
      int a = Math.round(opacity * 2.55f),
        edge = Math.round(border * 2.55f);
      fill = new LinearGradient(
        bounds.left,
        bounds.top,
        bounds.right,
        bounds.bottom,
        new int[] {
          alpha(blend(base, Color.WHITE, effects ? .32f : .09f), a),
          alpha(blend(base, accent, .21f), a),
          alpha(blend(base, accent, .1f), Math.min(255, a + 25)),
        },
        new float[] { 0, .45f, 1 },
        Shader.TileMode.CLAMP
      );
      line = new LinearGradient(
        bounds.left,
        bounds.top,
        bounds.right,
        bounds.bottom,
        new int[] {
          alpha(Color.WHITE, edge),
          alpha(accent, edge),
          alpha(Color.WHITE, edge / 2),
          alpha(accent, edge),
        },
        null,
        Shader.TileMode.CLAMP
      );
      if (effects) {
        shine = new RadialGradient(
          bounds.left + w * .05f,
          bounds.top,
          w * .85f,
          new int[] { alpha(Color.WHITE, 75), alpha(Color.WHITE, 0) },
          null,
          Shader.TileMode.CLAMP
        );
        corner = new RadialGradient(
          bounds.right,
          bounds.bottom,
          w * .7f,
          new int[] { alpha(accent, 90), alpha(accent, 0) },
          null,
          Shader.TileMode.CLAMP
        );
        glow = new RadialGradient(
          bounds.centerX(),
          bounds.bottom + 5,
          w * .45f,
          new int[] { alpha(accent, 125), alpha(accent, 0) },
          null,
          Shader.TileMode.CLAMP
        );
      }
    }

    @Override
    public void draw(Canvas canvas) {
      if (fill == null) return;
      canvas.save();
      canvas.clipPath(clip);
      paint.setStyle(Paint.Style.FILL);
      paint.setShader(fill);
      canvas.drawRect(bounds, paint);
      if (effects) {
        paint.setShader(shine);
        canvas.drawRect(bounds, paint);
        paint.setShader(corner);
        canvas.drawRect(bounds, paint);
        paint.setShader(glow);
        canvas.drawRect(bounds, paint);
      }
      canvas.restore();
      paint.setStyle(Paint.Style.STROKE);
      paint.setStrokeWidth(Math.max(1, radius / 18));
      paint.setShader(line);
      canvas.drawRoundRect(bounds, radius, radius, paint);
      paint.setShader(null);
      paint.setStyle(Paint.Style.FILL);
    }

    @Override
    public void setAlpha(int value) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
      return PixelFormat.TRANSLUCENT;
    }

    @Override
    public void getOutline(Outline outline) {
      outline.setRoundRect(getBounds(), radius);
    }
  }

  static final class Wall extends Drawable {

    final int base, accent;
    final Bitmap image;
    final boolean fit, effects;
    final int tint, opacity;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    Wall(int b, int a, Bitmap i, boolean f, int t, int o, boolean fx) {
      base = b;
      accent = a;
      image = i;
      fit = f;
      tint = t;
      opacity = o;
      effects = fx;
    }

    @Override
    public void draw(Canvas c) {
      Rect r = getBounds();
      float w = r.width(),
        h = r.height();
      if (w <= 0 || h <= 0) return;
      c.save();
      c.translate(r.left, r.top);
      c.clipRect(0, 0, w, h);
      p.setShader(
        new LinearGradient(
          0,
          0,
          w,
          h,
          new int[] {
            blend(base, accent, .18f),
            base,
            blend(base, accent, .32f),
          },
          null,
          Shader.TileMode.CLAMP
        )
      );
      c.drawRect(0, 0, w, h, p);
      if (effects) {
        p.setShader(
          new RadialGradient(
            w * .75f,
            h * .38f,
            w * .95f,
            new int[] { alpha(accent, 85), alpha(accent, 0) },
            null,
            Shader.TileMode.CLAMP
          )
        );
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        for (int i = 0; i < 3; i++) {
          float offset = i * h * .25f;
          Path wave = new Path();
          wave.moveTo(-w * .25f, h * .64f + offset);
          wave.cubicTo(
            w * .22f,
            h * .14f + offset,
            w * .57f,
            h * .93f + offset,
            w * 1.2f,
            h * .22f + offset
          );
          wave.lineTo(w * 1.2f, h * 1.4f);
          wave.lineTo(-w * .25f, h * 1.4f);
          wave.close();
          p.setShader(
            new LinearGradient(
              0,
              h * .35f + offset,
              w,
              h * .8f + offset,
              new int[] {
                alpha(accent, 100),
                alpha(blend(base, accent, .4f), 200),
                alpha(base, 240),
              },
              null,
              Shader.TileMode.CLAMP
            )
          );
          c.drawPath(wave, p);
          p.setShader(null);
          p.setStyle(Paint.Style.STROKE);
          p.setColor(alpha(accent, 115));
          p.setStrokeWidth(1.5f);
          c.drawPath(wave, p);
          p.setStyle(Paint.Style.FILL);
        }
      }
      if (image != null && !image.isRecycled()) {
        p.setShader(null);
        p.setAlpha(Math.round(opacity * 2.55f));
        float s = fit
          ? Math.min(w / image.getWidth(), h / image.getHeight())
          : Math.max(w / image.getWidth(), h / image.getHeight());
        float x = (w - image.getWidth() * s) / 2,
          y = (h - image.getHeight() * s) / 2;
        c.drawBitmap(
          image,
          null,
          new RectF(x, y, x + image.getWidth() * s, y + image.getHeight() * s),
          p
        );
        p.setAlpha(255);
        if (tint > 0) {
          p.setColor(alpha(accent, Math.round((tint * opacity) / 100f)));
          c.drawRect(0, 0, w, h, p);
        }
      }
      p.setShader(null);
      c.restore();
    }

    @Override
    public void setAlpha(int a) {}

    @Override
    public void setColorFilter(ColorFilter f) {}

    @Override
    public int getOpacity() {
      return PixelFormat.OPAQUE;
    }
  }

  static final class BatteryRing extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int percent, accent, foreground;

    BatteryRing(Context c, int p, int a, int fg) {
      super(c);
      percent = p;
      accent = a;
      foreground = fg;
      setContentDescription(
        p < 0 ? "Battery unavailable" : "Battery " + p + " percent"
      );
    }

    @Override
    protected void onDraw(Canvas c) {
      super.onDraw(c);
      float d = Math.min(getWidth(), getHeight()),
        cx = getWidth() / 2f,
        cy = getHeight() / 2f;
      RectF ring = new RectF(
        cx - d * .41f,
        cy - d * .41f,
        cx + d * .41f,
        cy + d * .41f
      );
      paint.setStyle(Paint.Style.STROKE);
      paint.setStrokeWidth(d * .055f);
      paint.setStrokeCap(Paint.Cap.ROUND);
      paint.setColor(alpha(accent, 45));
      c.drawOval(ring, paint);
      paint.setColor(Color.WHITE);
      paint.setShader(
        new SweepGradient(
          cx,
          cy,
          new int[] { 0xff04eb9d, accent, 0xff04eb9d },
          null
        )
      );
      c.drawArc(ring, -90, Math.max(0, percent) * 3.6f, false, paint);
      paint.setShader(null);
      paint.setStyle(Paint.Style.FILL);
      paint.setColor(foreground);
      paint.setTextAlign(Paint.Align.CENTER);
      paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
      paint.setTextSize(d * .24f);
      c.drawText(percent < 0 ? "—" : percent + "%", cx, cy + d * .05f, paint);
      paint.setTextSize(d * .085f);
      paint.setTypeface(Typeface.DEFAULT);
      c.drawText("BATTERY", cx, cy + d * .22f, paint);
    }
  }
}
