package br.com.tradutor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

final class UiIcons {
    private UiIcons() {}

    static Drawable tinted(Context context, int resId, int color, int sizeDp) {
        Drawable raw = context.getDrawable(resId);
        if (raw == null) return null;
        Drawable copy = raw.mutate();
        copy.setTint(color);
        int size = Math.round(sizeDp * context.getResources().getDisplayMetrics().density);
        copy.setBounds(0, 0, size, size);
        return copy;
    }

    static Drawable flagDot(String code, int sizePx) {
        int[] stripes;
        switch (code) {
            case "nl":
                stripes = new int[]{0xffd93829, 0xfff8fafc, 0xff1b4fd8};
                break;
            case "fr":
                stripes = new int[]{0xff1b4fd8, 0xfff8fafc, 0xffd93829};
                break;
            case "de":
                stripes = new int[]{0xff1f2937, 0xffd93829, 0xffffc42e};
                break;
            case "en":
                stripes = new int[]{0xff1b4fd8, 0xffd93829, 0xfff8fafc};
                break;
            case "pt":
            default:
                stripes = new int[]{0xff0e9f6e, 0xffffc42e, 0xff1b4fd8};
                break;
        }
        boolean vertical = "fr".equals(code);
        return new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.Path clip = new android.graphics.Path();
            private final RectF rect = new RectF();

            @Override public void draw(Canvas canvas) {
                float w = getBounds().width();
                float h = getBounds().height();
                float cx = getBounds().exactCenterX();
                float cy = getBounds().exactCenterY();
                float r = Math.min(w, h) / 2f;
                rect.set(cx - r, cy - r, cx + r, cy + r);
                clip.reset();
                clip.addOval(rect, android.graphics.Path.Direction.CW);
                canvas.save();
                canvas.clipPath(clip);
                for (int i = 0; i < 3; i++) {
                    paint.setColor(stripes[i]);
                    if (vertical) {
                        float left = rect.left + (w * i / 3f);
                        float right = rect.left + (w * (i + 1) / 3f);
                        canvas.drawRect(left, rect.top, right, rect.bottom, paint);
                    } else {
                        float top = rect.top + (h * i / 3f);
                        float bottom = rect.top + (h * (i + 1) / 3f);
                        canvas.drawRect(rect.left, top, rect.right, bottom, paint);
                    }
                }
                canvas.restore();
                ring.setStyle(Paint.Style.STROKE);
                ring.setStrokeWidth(Math.max(1f, sizePx * 0.06f));
                ring.setColor(0x33000000);
                canvas.drawCircle(cx, cy, r - ring.getStrokeWidth() / 2f, ring);
            }

            @Override public int getIntrinsicWidth() { return sizePx; }
            @Override public int getIntrinsicHeight() { return sizePx; }
            @Override public void setAlpha(int alpha) {}
            @Override public void setColorFilter(ColorFilter colorFilter) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    static void attachPressScale(View view) {
        view.setOnTouchListener((v, event) -> {
            if (!v.isEnabled()) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().cancel();
                v.animate().scaleX(0.965f).scaleY(0.965f).setDuration(90)
                    .setInterpolator(new DecelerateInterpolator()).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().cancel();
                v.animate().scaleX(1f).scaleY(1f).setDuration(160)
                    .setInterpolator(new DecelerateInterpolator()).start();
            }
            return false;
        });
    }
}
