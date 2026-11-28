package local.gravitydesk;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.animation.PathInterpolator;
import android.widget.CompoundButton;

final class MaterialToggle extends CompoundButton {
    private final SettingsAppearance ink;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF track = new RectF();
    private final Path tick = new Path();
    private float progress;
    private ValueAnimator animator;

    MaterialToggle(Context context, SettingsAppearance ink) {
        super(context);
        this.ink = ink;
        setButtonDrawable(null);
        setClickable(true);
        setFocusable(true);
        setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        setAllCaps(false);
        setLetterSpacing(0f);
        setPaddingRelative(ink.dp(16), ink.dp(10), ink.dp(82), ink.dp(10));
    }

    @Override public CharSequence getAccessibilityClassName() { return "android.widget.Switch"; }

    @Override public void setChecked(boolean checked) {
        super.setChecked(checked);
        if (ink == null) return;
        if (animator != null) animator.cancel();
        float target = checked ? 1f : 0f;
        if (!isAttachedToWindow() || progress == target) {
            progress = target;
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(progress, target);
        animator.setDuration(175);
        animator.setInterpolator(new PathInterpolator(.2f, 0f, 0f, 1f));
        animator.addUpdateListener(frame -> {
            progress = (float) frame.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (animator != null) animator.cancel();
        progress = isChecked() ? 1f : 0f;
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float left = rtl ? ink.dp(17) : getWidth() - ink.dp(69);
        float cy = getHeight() * .5f;
        float rounding = ink.dp(16);
        float width = ink.dp(52);
        float inset = ink.dp(1);
        track.set(left, cy - rounding, left + width, cy + rounding);
        brush.setStyle(Paint.Style.FILL);
        brush.setColor(blend(ink.container, ink.primary, progress));
        canvas.drawRoundRect(track, rounding, rounding, brush);

        if (progress < 1f) {
            brush.setStyle(Paint.Style.STROKE);
            brush.setStrokeWidth(inset * 2f);
            brush.setColor(blend(ink.outline, ink.primary, progress));
            track.inset(inset, inset);
            canvas.drawRoundRect(track, rounding - inset, rounding - inset, brush);
        }

        float along = (16f + 20f * progress) / 52f;
        float cx = left + width * (rtl ? 1f - along : along);
        brush.setStyle(Paint.Style.FILL);
        brush.setColor(blend(ink.outline, ink.onPrimary, progress));
        canvas.drawCircle(cx, cy, ink.dp(8f + 4f * progress), brush);

        if (progress > .55f) {
            float unit = ink.dp(1f);
            tick.reset();
            tick.moveTo(cx - 4.5f * unit, cy);
            tick.lineTo(cx - 1.1f * unit, cy + 3.4f * unit);
            tick.lineTo(cx + 5.2f * unit, cy - 3.4f * unit);
            brush.setColor(ink.primary);
            brush.setAlpha(Math.round(255f * (progress - .55f) / .45f));
            brush.setStyle(Paint.Style.STROKE);
            brush.setStrokeWidth(1.8f * unit);
            brush.setStrokeCap(Paint.Cap.ROUND);
            brush.setStrokeJoin(Paint.Join.ROUND);
            canvas.drawPath(tick, brush);
        }
    }

    private static int blend(int from, int to, float progress) {
        int red = channel(from >>> 16 & 255, to >>> 16 & 255, progress);
        int green = channel(from >>> 8 & 255, to >>> 8 & 255, progress);
        int blue = channel(from & 255, to & 255, progress);
        return 0xff000000 | (red << 16) | (green << 8) | blue;
    }

    private static int channel(int from, int to, float progress) {
        return Math.round(from + (to - from) * progress);
    }
}
