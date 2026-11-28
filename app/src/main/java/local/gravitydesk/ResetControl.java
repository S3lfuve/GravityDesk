package local.gravitydesk;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.ImageButton;

final class ResetControl extends ImageButton {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private final SettingsAppearance appearance;
    private int badgeHeight;

    ResetControl(Context context, SettingsAppearance ink, String title) {
        super(context);
        appearance = ink;
        badgeHeight = ink.dp(21);
        setBackgroundTintList(null);
        setStateListAnimator(null);
        setContentDescription("Сбросить настройку «" + title + "»");
        setTooltipText("Вернуть значение по умолчанию");
        setClickable(true);
        setFocusable(true);
        setBackground(null);
        paint.setColor(ink.onHighlight);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(ink.dp(1.5f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);

        float scale = ink.dp(15) / 18f;
        float radius = 5.65f * scale;
        arrow.addArc(new RectF(-radius, -radius, radius, radius), -38f, 310f);
        arrow.moveTo(-2.8f * scale, -7.8f * scale);
        arrow.lineTo(.20f * scale, -5.65f * scale);
        arrow.lineTo(-2.8f * scale, -3.45f * scale);
    }

    void setBadgeHeight(int height) {
        if (badgeHeight == height) return;
        badgeHeight = height;
        updateBackground(getHeight());
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateBackground(h);
    }

    private void updateBackground(int height) {
        if (height == 0) return;
        int top = Math.max(0, (height - badgeHeight) / 2);
        int bottom = Math.max(0, height - badgeHeight - top);
        setBackground(new RippleDrawable(ColorStateList.valueOf(appearance.ripple),
                new InsetDrawable(appearance.round(appearance.highlight, 12), 0, top, 0, bottom), null));
    }

    @Override public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setAlpha(enabled ? 1f : .4f);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int state = canvas.save();
        canvas.translate(getWidth() * .5f, getHeight() * .5f);
        canvas.drawPath(arrow, paint);
        canvas.restoreToCount(state);
    }
}
