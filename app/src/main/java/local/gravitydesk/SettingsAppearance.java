package local.gravitydesk;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.widget.SeekBar;

final class SettingsAppearance {
    final boolean dark;
    final int background, surface, container, ink, secondaryInk, primary, onPrimary,
            highlight, onHighlight, outline, track, ripple;
    private final float density;

    SettingsAppearance(Context context) {
        dark = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        density = context.getResources().getDisplayMetrics().density;

        if (Build.VERSION.SDK_INT >= 31) {
            background = context.getColor(dark ? android.R.color.system_neutral1_900 : android.R.color.system_neutral1_10);
            surface = context.getColor(dark ? android.R.color.system_neutral1_800 : android.R.color.system_neutral1_50);
            container = context.getColor(dark ? android.R.color.system_neutral1_700 : android.R.color.system_neutral1_100);
            ink = context.getColor(dark ? android.R.color.system_neutral1_50 : android.R.color.system_neutral1_900);
            secondaryInk = context.getColor(dark ? android.R.color.system_neutral2_200 : android.R.color.system_neutral2_700);
            primary = context.getColor(dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_700);
            onPrimary = context.getColor(dark ? android.R.color.system_accent1_800 : android.R.color.system_accent1_0);
            highlight = context.getColor(dark ? android.R.color.system_accent2_800 : android.R.color.system_accent2_100);
            onHighlight = context.getColor(dark ? android.R.color.system_accent2_100 : android.R.color.system_accent2_900);
            outline = context.getColor(dark ? android.R.color.system_neutral2_400 : android.R.color.system_neutral2_500);
            track = context.getColor(dark ? android.R.color.system_accent1_700 : android.R.color.system_accent1_100);
        } else {
            background = dark ? 0xff15131b : 0xfffcf8ff;
            surface = dark ? 0xff231f2a : 0xfff3edf8;
            container = dark ? 0xff312b39 : 0xffeae1f3;
            ink = dark ? 0xffede6f3 : 0xff201a28;
            secondaryInk = dark ? 0xffcec2d5 : 0xff514659;
            primary = dark ? 0xffd2b9ff : 0xff62458a;
            onPrimary = dark ? 0xff371d5b : 0xffffffff;
            highlight = dark ? 0xff3e314d : 0xffeedfff;
            onHighlight = dark ? 0xffeedfff : 0xff271733;
            outline = dark ? 0xffa096a5 : 0xff79707f;
            track = dark ? 0xff51376f : 0xffebdcff;
        }
        ripple = (ink & 0x00ffffff) | 0x24000000;
    }

    int dp(float value) { return Math.round(value * density); }

    GradientDrawable round(int color, int radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(color);
        result.setCornerRadius(dp(radius));
        return result;
    }

    GradientDrawable segment(boolean first, boolean last) {
        float top = dp(first ? 24 : 7);
        float bottom = dp(last ? 24 : 7);
        GradientDrawable shape = round(surface, 0);
        shape.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
        return shape;
    }

    RippleDrawable action(int color) {
        return new RippleDrawable(ColorStateList.valueOf(ripple), round(color, 36), round(0xffffffff, 36));
    }

    RippleDrawable toggle(boolean first, boolean last) {
        return new RippleDrawable(ColorStateList.valueOf(ripple), segment(first, last), null);
    }

    void style(SeekBar slider) {
        GradientDrawable bar = round(track, 6);
        ClipDrawable progress = new ClipDrawable(round(primary, 6), Gravity.START, ClipDrawable.HORIZONTAL);
        LayerDrawable layers = new LayerDrawable(new android.graphics.drawable.Drawable[]{bar, progress});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        for (int i = 0; i < 2; i++) {
            layers.setLayerHeight(i, dp(10));
            layers.setLayerGravity(i, Gravity.CENTER_VERTICAL | Gravity.FILL_HORIZONTAL);
        }
        slider.setProgressTintList(null);
        slider.setThumbTintList(null);
        slider.setProgressDrawable(layers);
        slider.setThumb(sized(primary, 5, 7, 29));
        slider.setSplitTrack(false);
        slider.setMaxHeight(dp(34));
        slider.setPadding(dp(4), 0, dp(4), 0);
    }

    private GradientDrawable sized(int color, int radius, int width, int height) {
        GradientDrawable result = round(color, radius);
        result.setSize(dp(width), dp(height));
        return result;
    }
}
