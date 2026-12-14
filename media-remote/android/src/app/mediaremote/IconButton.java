package app.mediaremote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/** A rounded tile that draws a media icon (or a short text) and fires on press. */
public class IconButton extends View {
    public static final int PLAY_PAUSE = 1, NEXT = 2, PREV = 3, STOP = 4,
            VOL_DOWN = 5, VOL_UP = 6, MUTE = 7, TEXT = 8, FULLSCREEN = 9;

    public interface OnFire {
        void onFire();
    }

    private final int icon;
    private final String text;
    private final String caption;
    private final int color;
    private final int pressedColor;
    private boolean repeat;
    private OnFire onFire;
    private boolean down;

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint captionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final Handler handler = new Handler();
    private final float dp;

    private final Runnable repeater = new Runnable() {
        @Override
        public void run() {
            if (down && onFire != null) {
                onFire.onFire();
                handler.postDelayed(this, 130);
            }
        }
    };

    public IconButton(Context ctx, int icon, String text, String caption, int color, int pressedColor) {
        super(ctx);
        this.icon = icon;
        this.text = text;
        this.caption = caption;
        this.color = color;
        this.pressedColor = pressedColor;
        dp = ctx.getResources().getDisplayMetrics().density;
        fg.setColor(0xFFFFFFFF);
        fg.setStyle(Paint.Style.FILL);
        stroke.setColor(0xFFFFFFFF);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
        captionPaint.setColor(0xB3FFFFFF);
        captionPaint.setTextAlign(Paint.Align.CENTER);
        captionPaint.setTextSize(12 * ctx.getResources().getDisplayMetrics().scaledDensity);
        setClickable(true);
        setFocusable(true);
        StringBuilder cd = new StringBuilder();
        if (text != null) cd.append(text).append(' ');
        if (caption != null) cd.append(caption);
        setContentDescription(cd.toString().trim());
    }

    /** Keep firing while held (for volume). */
    public IconButton setRepeat(boolean r) {
        repeat = r;
        return this;
    }

    public IconButton setOnFire(OnFire f) {
        onFire = f;
        return this;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) {
            return false;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                down = true;
                invalidate();
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (onFire != null) {
                    onFire.onFire();
                }
                if (repeat) {
                    handler.postDelayed(repeater, 400);
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                down = false;
                handler.removeCallbacks(repeater);
                invalidate();
                if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    performClick();
                }
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        down = false;
        handler.removeCallbacks(repeater);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float pad = 4 * dp;
        rect.set(pad, pad, w - pad, h - pad);
        bg.setColor(down ? pressedColor : color);
        c.drawRoundRect(rect, 18 * dp, 18 * dp, bg);

        float capH = caption != null ? 18 * dp : 0;
        float cx = w / 2f;
        float cy = (h - capH) / 2f + (caption != null ? 4 * dp : 0);
        float s = Math.min(w, h - capH) * 0.36f; // icon size
        if (down) {
            s *= 0.94f;
        }
        stroke.setStrokeWidth(Math.max(2f, s * 0.11f));
        path.reset();
        switch (icon) {
            case PLAY_PAUSE: {
                float tri = s * 0.95f;
                float left = cx - s * 0.75f;
                triangle(left, cy, tri, true);
                float bw = s * 0.2f;
                float bx = cx + s * 0.25f;
                bar(bx, cy, bw, tri);
                bar(bx + bw * 1.7f, cy, bw, tri);
                break;
            }
            case NEXT: {
                float t = s * 0.8f;
                triangle(cx - s * 0.75f, cy, t, true);
                triangle(cx - s * 0.15f, cy, t, true);
                bar(cx + s * 0.6f, cy, s * 0.14f, t);
                break;
            }
            case PREV: {
                float t = s * 0.8f;
                bar(cx - s * 0.74f, cy, s * 0.14f, t);
                triangle(cx + s * 0.75f, cy, t, false);
                triangle(cx + s * 0.15f, cy, t, false);
                break;
            }
            case STOP: {
                float half = s * 0.4f;
                c.drawRoundRect(new RectF(cx - half, cy - half, cx + half, cy + half), 3 * dp, 3 * dp, fg);
                break;
            }
            case FULLSCREEN: {
                // four corner brackets
                float o = s * 0.55f, l = s * 0.28f;
                stroke.setStrokeCap(Paint.Cap.SQUARE);
                for (int sx = -1; sx <= 1; sx += 2) {
                    for (int sy = -1; sy <= 1; sy += 2) {
                        float x = cx + sx * o, y = cy + sy * o;
                        c.drawLine(x, y, x - sx * l, y, stroke);
                        c.drawLine(x, y, x, y - sy * l, stroke);
                    }
                }
                stroke.setStrokeCap(Paint.Cap.ROUND);
                break;
            }
            case VOL_DOWN:
            case VOL_UP:
            case MUTE: {
                float sx = cx - s * 0.35f;
                speaker(sx, cy, s * 0.8f);
                c.drawPath(path, fg);
                path.reset();
                float mx = cx + s * 0.45f;
                float m = s * 0.22f;
                if (icon == VOL_DOWN || icon == VOL_UP) {
                    c.drawLine(mx - m, cy, mx + m, cy, stroke);
                }
                if (icon == VOL_UP) {
                    c.drawLine(mx, cy - m, mx, cy + m, stroke);
                }
                if (icon == MUTE) {
                    c.drawLine(mx - m, cy - m, mx + m, cy + m, stroke);
                    c.drawLine(mx - m, cy + m, mx + m, cy - m, stroke);
                }
                break;
            }
            case TEXT:
            default:
                if (text != null) {
                    float ts = Math.min(s * 1.0f, 30 * dp);
                    if (text.length() > 3) {
                        ts = Math.min(ts, (w - 2 * pad - 12 * dp) / (text.length() * 0.62f));
                    }
                    textPaint.setTextSize(ts);
                    c.drawText(text, cx, cy - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint);
                }
                break;
        }
        if (!path.isEmpty()) {
            c.drawPath(path, fg);
        }
        if (caption != null) {
            c.drawText(caption, cx, h - pad - 8 * dp, captionPaint);
        }
    }

    /** Adds a triangle of height t, pointing right (or left) from x. */
    private void triangle(float x, float cy, float t, boolean right) {
        float len = t * 0.87f;
        path.moveTo(x, cy - t / 2f);
        path.lineTo(x, cy + t / 2f);
        path.lineTo(right ? x + len : x - len, cy);
        path.close();
    }

    private void bar(float x, float cy, float bw, float t) {
        path.addRect(x, cy - t / 2f, x + bw, cy + t / 2f, Path.Direction.CW);
    }

    private void speaker(float cx, float cy, float t) {
        float bw = t * 0.32f, bh = t * 0.42f;
        float left = cx - t * 0.5f;
        path.moveTo(left, cy - bh / 2f);
        path.lineTo(left + bw, cy - bh / 2f);
        path.lineTo(left + t * 0.78f, cy - t / 2f);
        path.lineTo(left + t * 0.78f, cy + t / 2f);
        path.lineTo(left + bw, cy + bh / 2f);
        path.lineTo(left, cy + bh / 2f);
        path.close();
    }
}
