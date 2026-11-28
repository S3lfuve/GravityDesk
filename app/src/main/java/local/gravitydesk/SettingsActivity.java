package local.gravitydesk;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.database.ContentObserver;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public final class SettingsActivity extends Activity {
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private SharedPreferences prefs;
    private SettingsAppearance ink;
    private TextView status, statusDetail;
    private View statusDot;
    private Button testButton;
    private boolean supported, foreground, granted;
    private ScrollView scroll;
    private LinearLayout screen;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable recheckAccess = () -> checkAccess(false);
    private final Runnable accessTimeout = this::accessTimedOut;
    private long accessProbe;
    private final ContentObserver statusObserver = new ContentObserver(main) {
        @Override public void onChange(boolean selfChange) {
            if (accessProbe != 0L && SettingsProvider.accessConfirmed(accessProbe)) finishAccess(true);
            refreshStatus();
        }
    };

    @Override public void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        prefs = ModuleSettings.preferences(this);
        ink = new SettingsAppearance(this);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackgroundColor(ink.background);
        screen = column();
        screen.setPadding(dp(18), dp(20), dp(18), dp(24));
        scroll.addView(screen);
        setContentView(scroll);
        configureInsets(scroll);
        showGate(true);
    }

    private void buildSettings() {
        LinearLayout content = screen;
        content.removeAllViews();
        TextView title = text("Gravity Desk", 42, ink.ink);
        title.setTypeface(MEDIUM);
        title.setLetterSpacing(-.033f);
        title.setAccessibilityHeading(true);
        title.setPadding(dp(6), 0, 0, dp(4));
        content.addView(title);

        addStatus(content);
        addSwitch(content, "Включить физику", ModuleSettings.ENABLED, ModuleSettings.DEFAULT_ENABLED, true, true, 12);
        testButton = new Button(this);
        testButton.setText("Тестировать физику");
        testButton.setTextSize(16);
        testButton.setTypeface(MEDIUM);
        testButton.setAllCaps(false);
        testButton.setMinHeight(dp(56));
        testButton.setStateListAnimator(null);
        testButton.setBackgroundTintList(null);
        testButton.setBackground(null);
        addWithTop(content, testButton, 10);
        testButton.setOnClickListener(v -> testOnHome());

        section(content, "Встряхивание");
        addSlider(content, "Чувствительность", ModuleSettings.SENSITIVITY, 0, 100, 1, ModuleSettings.DEFAULT_SENSITIVITY, "%", true, false);
        addSlider(content, "Продолжительность", ModuleSettings.DURATION, 15, 50, 100, ModuleSettings.DEFAULT_DURATION, "с", false, true);
        TextView gesture = text("Встряхните телефон на рабочем столе. Повторите, чтобы вернуть значки.", 13, ink.secondaryInk);
        gesture.setPadding(dp(12), dp(7), dp(12), 0);
        content.addView(gesture);

        section(content, "Движение");
        addSlider(content, "Гравитация", ModuleSettings.GRAVITY, 40, 180, 1, ModuleSettings.DEFAULT_GRAVITY, "×", true, false);
        addSlider(content, "Сила отскока", ModuleSettings.BOUNCE, 0, 65, 1, ModuleSettings.DEFAULT_BOUNCE, "%", false, false);
        addSlider(content, "Трение", ModuleSettings.FRICTION, 5, 85, 1, ModuleSettings.DEFAULT_FRICTION, "%", false, false);
        addSlider(content, "Скорость возврата", ModuleSettings.RETURN_SPEED, 60, 175, 1, ModuleSettings.DEFAULT_RETURN_SPEED, "×", false, true);

        section(content, "Элементы");
        addSwitch(content, "Двигать виджеты", ModuleSettings.WIDGETS, ModuleSettings.DEFAULT_WIDGETS, true, false, 0);
        addSwitch(content, "Двигать значки в доке", ModuleSettings.DOCK, ModuleSettings.DEFAULT_DOCK, false, true, 3);
    }

    private void configureInsets(ScrollView scroll) {
        if (Build.VERSION.SDK_INT < 30) return;
        getWindow().setDecorFitsSystemWindows(false);
        WindowInsetsController bars = getWindow().getInsetsController();
        if (bars != null) {
            int flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            bars.setSystemBarsAppearance(ink.dark ? 0 : flags, flags);
        }
        scroll.setOnApplyWindowInsetsListener((view, window) -> {
            Insets insets = window.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            scroll.setPadding(insets.left, insets.top, insets.right, insets.bottom);
            return window;
        });
        scroll.requestApplyInsets();
    }

    private void addStatus(LinearLayout content) {
        LinearLayout card = column();
        card.setPadding(dp(20), dp(17), dp(20), dp(18));
        card.setBackground(ink.round(ink.highlight, 28));
        addWithTop(content, card, 12);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        statusDot = new View(this);
        statusDot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams dot = new LinearLayout.LayoutParams(dp(9), dp(9));
        dot.setMarginEnd(dp(10));
        row.addView(statusDot, dot);
        status = text("", 18, ink.onHighlight);
        status.setTypeface(MEDIUM);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        row.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(row);
        statusDetail = text("", 14, ink.onHighlight);
        statusDetail.setPadding(0, dp(6), 0, 0);
        card.addView(statusDetail);
    }

    @Override protected void onResume() {
        super.onResume();
        supported = LauncherProfile.matchesInstalled(this) && isDefaultLauncher();
        getContentResolver().registerContentObserver(ModuleSettings.STATUS, false, statusObserver);
        foreground = true;
        checkAccess(true);
    }

    @Override protected void onPause() {
        foreground = false;
        SettingsProvider.cancelAccess(accessProbe);
        accessProbe = 0L;
        main.removeCallbacks(recheckAccess);
        main.removeCallbacks(accessTimeout);
        getContentResolver().unregisterContentObserver(statusObserver);
        super.onPause();
    }

    private void checkAccess(boolean opening) {
        if (!foreground || accessProbe != 0L) return;
        if (opening) showGate(true);
        accessProbe = SettingsProvider.requestAccess();
        getContentResolver().notifyChange(ModuleSettings.ACCESS, null, 0);
        main.postDelayed(accessTimeout, 2_200L);
    }

    private void accessTimedOut() {
        if (accessProbe != 0L) finishAccess(SettingsProvider.accessConfirmed(accessProbe));
    }

    private void finishAccess(boolean connected) {
        SettingsProvider.cancelAccess(accessProbe);
        accessProbe = 0L;
        main.removeCallbacks(accessTimeout);
        if (!foreground) return;
        if (connected) {
            if (!granted) {
                granted = true;
                buildSettings();
            }
            refreshStatus();
        } else {
            showGate(false);
        }
        main.postDelayed(recheckAccess, connected ? 12_000L : 7_000L);
    }

    private boolean controlsAllowed() {
        return foreground && granted;
    }

    private void showGate(boolean waiting) {
        granted = false;
        status = statusDetail = null;
        statusDot = null;
        testButton = null;
        screen.removeAllViews();
        scroll.scrollTo(0, 0);
        TextView name = text("Gravity Desk", 39, ink.ink);
        name.setTypeface(MEDIUM);
        screen.addView(name);
        LinearLayout banner = column();
        banner.setBackground(ink.round(ink.highlight, 28));
        banner.setPadding(dp(21), dp(20), dp(21), dp(19));
        addWithTop(screen, banner, 21);

        TextView heading = text(waiting ? "Проверяем доступ" : "Выдайте права приложению",
                21, ink.onHighlight);
        heading.setTypeface(MEDIUM);
        heading.setAccessibilityHeading(true);
        heading.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        banner.addView(heading);
        String instructions = waiting ? "Ожидаем ответ от Oplus Launcher."
                : "Включите Gravity Desk в LSPosed, отметьте Oplus Launcher в области действия "
                        + "и откройте рабочий стол.";
        addWithTop(banner, text(instructions, 15, ink.onHighlight), 8);
    }

    private static Intent homeIntent() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private boolean isDefaultLauncher() {
        ResolveInfo home = getPackageManager().resolveActivity(homeIntent(), 0);
        return home != null && home.activityInfo != null
                && LauncherProfile.PACKAGE.equals(home.activityInfo.packageName)
                && LauncherProfile.ACTIVITY.equals(home.activityInfo.name);
    }

    private void testOnHome() {
        if (!controlsAllowed() || !supported || !isDefaultLauncher()) return;
        long request = SettingsProvider.queueTest();
        try {
            startActivity(homeIntent().setClassName(LauncherProfile.PACKAGE, LauncherProfile.ACTIVITY));
            changed();
        } catch (ActivityNotFoundException | SecurityException e) {
            SettingsProvider.cancelTest(request);
            refreshStatus();
            Toast.makeText(this, "Не удалось открыть системный рабочий стол", Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshStatus() {
        if (!controlsAllowed() || status == null || testButton == null) return;
        Bundle signal = SettingsProvider.currentStatus();
        int state = signal.getInt(ModuleSettings.STATE);
        boolean enabled = prefs.getBoolean(ModuleSettings.ENABLED, ModuleSettings.DEFAULT_ENABLED);
        boolean canTest = enabled && supported && state != ModuleSettings.ERROR
                && state != ModuleSettings.UNSUPPORTED;
        if (testButton.getBackground() == null || canTest != testButton.isEnabled()) {
            testButton.setBackground(ink.action(canTest ? ink.primary : ink.container));
            testButton.setTextColor(canTest ? ink.onPrimary : ink.secondaryInk);
        }
        testButton.setEnabled(canTest);
        long age = SystemClock.elapsedRealtime() - signal.getLong(ModuleSettings.TIME);
        String title;
        String detail;
        if (!supported || state == ModuleSettings.UNSUPPORTED) {
            title = "Лаунчер не поддерживается";
            detail = "Gravity Desk работает с проверенной сборкой Oplus Launcher 17.3.12.";
        } else if (state == ModuleSettings.ERROR) {
            title = "Физика остановилась";
            detail = "Перезапустите лаунчер. Если ошибка повторится, проверьте Logcat по тегу GravityDesk.";
        } else if (state == 0 || age > 300_000L) {
            title = "Ожидание подключения LSPosed";
            detail = "Включите Gravity Desk в LSPosed и выберите Oplus Launcher в области действия.";
        } else if (!enabled) {
            title = "Физика выключена";
            detail = "Модуль подключён к Oplus Launcher.";
        } else if (signal.getLong(ModuleSettings.TEST) != 0L) {
            title = "Открываем рабочий стол";
            detail = "Значки придут в движение, когда откроется рабочий стол.";
        } else {
            switch (state) {
                case ModuleSettings.READY: title = "Готов к встряхиванию"; break;
                case ModuleSettings.ACTIVE: title = "Физика активна"; break;
                case ModuleSettings.RETURNING: title = "Возвращаем значки на места"; break;
                case ModuleSettings.NO_SENSOR: title = "Встряхивание недоступно"; break;
                case ModuleSettings.NO_ITEMS: title = "На странице нет подходящих элементов"; break;
                default: title = "Подключено к Oplus Launcher"; break;
            }
            detail = state == ModuleSettings.NO_SENSOR
                    ? "Пробный запуск доступен и использует гравитацию вниз."
                    : "Запустить эффект можно на рабочем столе.";
        }
        statusDot.setBackground(ink.round(canTest && state >= ModuleSettings.PAUSED
                && state <= ModuleSettings.RETURNING ? ink.onHighlight : ink.outline, 8));
        status.setText(title);
        statusDetail.setText(detail);
    }

    private void changed() {
        getContentResolver().notifyChange(ModuleSettings.CONTROL, null, 0);
        refreshStatus();
    }

    private void addSwitch(LinearLayout parent, String title, String key, boolean fallback,
            boolean first, boolean last, int top) {
        MaterialToggle toggle = new MaterialToggle(this, ink);
        toggle.setText(title);
        toggle.setTextSize(16);
        toggle.setTextColor(ink.ink);
        toggle.setTypeface(MEDIUM);
        toggle.setMinHeight(dp(64));
        toggle.setBackground(ink.toggle(first, last));
        toggle.setChecked(prefs.getBoolean(key, fallback));

        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (!controlsAllowed()) return;
            prefs.edit().putBoolean(key, checked).apply();
            changed();
        });
        addWithTop(parent, toggle, top);
    }

    private void addSlider(LinearLayout parent, String title, String key, int min, int max,
            int step, int fallback, String suffix, boolean first, boolean last) {
        int saved = prefs.getInt(key, fallback);
        LinearLayout panel = column();
        panel.setPaddingRelative(dp(16), dp(5), dp(8), dp(5));
        panel.setBackground(ink.segment(first, last));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(text(title, 16, ink.ink), new LinearLayout.LayoutParams(0, -2, 1));
        TextView value = text(format(saved, suffix), 13, ink.onHighlight);
        value.setTypeface(MEDIUM);
        value.setBackground(ink.round(ink.highlight, 12));
        value.setGravity(Gravity.CENTER);
        value.setMinWidth(dp(48));
        value.setPadding(dp(6), dp(2), dp(6), dp(2));
        value.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(value);
        ResetControl reset = new ResetControl(this, ink, title);
        reset.setEnabled(saved != fallback);
        LinearLayout.LayoutParams resetLayout = new LinearLayout.LayoutParams(dp(48), dp(48));
        resetLayout.setMarginStart(dp(5));
        row.addView(reset, resetLayout);
        value.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            int width = r - l;
            if (resetLayout.width != width) {
                resetLayout.width = width;
                reset.setLayoutParams(resetLayout);
            }
            reset.setBadgeHeight(b - t);
        });
        panel.addView(row);
        SeekBar slider = new SeekBar(this);
        slider.setContentDescription(title);
        if (Build.VERSION.SDK_INT >= 30) slider.setStateDescription(value.getText());
        slider.setMax(max - min);
        ink.style(slider);
        slider.setProgress(saved / step - min);
        reset.setOnClickListener(v -> {
            if (!controlsAllowed()) return;
            prefs.edit().remove(key).apply();
            slider.setProgress(fallback / step - min);
            reset.setEnabled(false);
            changed();
        });
        panel.addView(slider, new LinearLayout.LayoutParams(-1, dp(45)));
        addWithTop(parent, panel, first ? 0 : 3);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                int amount = (min + progress) * step;
                String formatted = format(amount, suffix);
                value.setText(formatted);
                reset.setEnabled(amount != fallback);
                if (Build.VERSION.SDK_INT >= 30) bar.setStateDescription(formatted);
                if (fromUser && controlsAllowed()) {
                    prefs.edit().putInt(key, amount).apply();
                    changed();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
    }

    private static String format(int value, String suffix) {
        if ("%".equals(suffix)) return value + " %";
        if ("с".equals(suffix)) return String.format(Locale.getDefault(), "%.1f с", value / 1000f);
        return String.format(Locale.getDefault(), "%.2f×", value / 100f);
    }

    private void section(LinearLayout parent, String title) {
        TextView heading = text(title, 17, ink.primary);
        heading.setTypeface(MEDIUM);
        heading.setAccessibilityHeading(true);
        heading.setPadding(dp(12), 0, 0, dp(8));
        addWithTop(parent, heading, 19);
    }

    private LinearLayout column() {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        return group;
    }

    private void addWithTop(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        parent.addView(child, params);
    }

    private TextView text(CharSequence value, float size, int color) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        return text;
    }

    private int dp(float value) { return ink.dp(value); }
}
