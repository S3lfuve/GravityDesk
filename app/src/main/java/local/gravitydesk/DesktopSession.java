package local.gravitydesk;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

final class DesktopSession implements MotionWorker.Listener, SettingsLink.Listener {
    interface FailureHandler {
        void disable(Throwable cause, boolean unsupported);
    }

    private static final long SHAKE_START_WINDOW_MS = 3_000L;
    private static final long START_RETRY_MS = 140L;
    private static final long GEOMETRY_GRACE_MS = 600L;
    private final Activity activity;
    private final OplusLauncher launcher;
    private final FailureHandler failure;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MotionWorker motion;
    private final SettingsLink link;
    private final DesktopTouch input;
    private final ViewTreeObserver.OnPreDrawListener preDraw = this::onPreDraw;
    private final Runnable retryStart = this::refreshSafely;
    private ViewTreeObserver observer;
    private ModuleSettings settings;
    private DesktopLayout layout;
    private long epoch, generation, pendingTest, expires, handledTest, shakeUntil, nextAttempt;
    private long geometryChangedAt;
    private int rotation, reported;
    private boolean resumed, tracking, sensorAvailable = true, returning, suspended, closed;

    DesktopSession(Activity activity, OplusLauncher launcher, FailureHandler failure) {
        this.activity = activity;
        this.launcher = launcher;
        this.failure = failure;
        input = new DesktopTouch(ViewConfiguration.get(activity).getScaledTouchSlop());
        motion = new MotionWorker(activity.getApplicationContext(), main, this);
        link = new SettingsLink(activity.getApplicationContext(), motion.handler(), main, this);
    }

    void resume() throws ReflectiveOperationException {
        if (resumed || closed) return;
        resumed = true;
        link.resume();
        observer = activity.getWindow().getDecorView().getViewTreeObserver();
        observer.addOnPreDrawListener(preDraw);
        refresh();
    }

    void pause() {
        if (!resumed) return;
        resumed = false;
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(preDraw);
        observer = null;
        settings = null;
        shakeUntil = 0L;
        main.removeCallbacks(retryStart);
        input.reset();
        freezeMotion();
        reported = ModuleSettings.PAUSED;
        link.pause();
    }

    void stop() {
        endInvalidLayout("desktop became hidden");
    }

    void focus(boolean focused) throws ReflectiveOperationException {
        if (!resumed) return;
        if (focused) {
            refresh();
        } else {
            input.reset();
            freezeMotion();
            report(ModuleSettings.PAUSED);
        }
    }

    void changingConfiguration() {
        input.reset();
        try {
            endNow();
        } finally {
            setTracking(false, rotation);
        }
    }

    boolean touch(MotionEvent event) {
        long time = event.getEventTime();
        boolean consume = input.consumes();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                input.down(time, event.getX(), event.getY(), layout != null);
                return input.consumes();
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP:
                input.move(time, event.getX(), event.getY(), event.getPointerCount());
                break;
            case MotionEvent.ACTION_UP:
                if (input.up(time, event.getX(), event.getY())) beginReturn();
                retryAfterTouch();
                break;
            case MotionEvent.ACTION_CANCEL:
                input.reset();
                retryAfterTouch();
                break;
            default:
                break;
        }
        return consume;
    }

    void close(int finalState) {
        if (closed) return;
        closed = true;
        try {
            pause();
            endNow();
        } finally {
            link.close(finalState);
            motion.shutdown();
        }
    }

    private boolean onPreDraw() {
        refreshSafely();
        return true;
    }

    private void refreshSafely() {
        try {
            refresh();
        } catch (Throwable e) {
            failure.disable(e, false);
        }
    }

    private void refresh() throws ReflectiveOperationException {
        if (!resumed || closed || settings == null) return;
        if (!activity.hasWindowFocus()) {
            freezeMotion();
            return;
        }
        Display display = activity.getDisplay();
        if (display == null || display.getState() != Display.STATE_ON) {
            endNow();
            freezeMotion();
            report(ModuleSettings.PAUSED);
            return;
        }
        if (!settings.enabled) {
            shakeUntil = 0L;
            setSuspended(false);
            setTracking(false, display.getRotation());
            if (layout == null) report(ModuleSettings.DISABLED);
            else beginReturn();
            return;
        }
        long now = SystemClock.elapsedRealtime();
        ViewGroup cell = launcher.currentCell(activity, launcher.workspace(activity));
        if (cell == null) {
            endInvalidLayout("launcher left the desktop");
            setTracking(false, rotation);
            report(ModuleSettings.PAUSED);
            if (hasStartRequest(now)) scheduleStart(START_RETRY_MS);
            return;
        }
        int currentRotation = display.getRotation();
        if (layout != null && !acceptLayoutChange(layout.change(cell, currentRotation), now)) return;
        setTracking(true, currentRotation);
        setSuspended(false);
        if (layout == null) tryStart(cell, now);
    }

    private void tryStart(ViewGroup cell, long now) throws ReflectiveOperationException {
        if (shakeUntil != 0L && now >= shakeUntil) {
            shakeUntil = 0L;
            HookEntry.log("Shake start expired before the desktop was ready", null);
        }
        if (!hasStartRequest(now)) {
            if (now >= nextAttempt) report(sensorAvailable ? ModuleSettings.READY : ModuleSettings.NO_SENSOR);
            return;
        }
        if (input.blocksActivation(SystemClock.uptimeMillis()) || now < nextAttempt) {
            scheduleStart(Math.max(START_RETRY_MS, nextAttempt - now));
            return;
        }
        if (!start(cell)) {
            nextAttempt = now + START_RETRY_MS;
            report(ModuleSettings.NO_ITEMS);
            scheduleStart(START_RETRY_MS);
            return;
        }
        boolean test = pendingTest != 0L && now < expires;
        HookEntry.log(test ? "Physics started from test" : "Physics started from shake", null);
        shakeUntil = 0L;
        main.removeCallbacks(retryStart);
        if (test) {
            handledTest = pendingTest;
            pendingTest = 0L;
            link.acknowledge(handledTest);
        }
    }

    private boolean hasStartRequest(long now) {
        return (pendingTest != 0L && now < expires) || (shakeUntil != 0L && now < shakeUntil);
    }

    private void scheduleStart(long delay) {
        if (!main.hasCallbacks(retryStart)) main.postDelayed(retryStart, delay);
    }

    private void retryAfterTouch() {
        if (resumed && hasStartRequest(SystemClock.elapsedRealtime())) {
            main.removeCallbacks(retryStart);
            scheduleStart(0L);
        }
    }

    private boolean start(ViewGroup page) throws ReflectiveOperationException {
        DesktopLayout candidate = DesktopLayout.capture(launcher, launcher.dragLayer(activity),
                page, launcher.dock(activity), rotation, settings);
        if (candidate == null) return false;
        layout = candidate;
        layout.open();
        returning = false;
        ++generation;
        motion.start(generation, layout.makeWorld(), layout.size(), layout.unit());
        report(ModuleSettings.ACTIVE);
        return true;
    }

    private void beginReturn() {
        if (layout == null || returning) return;
        returning = true;
        motion.restore(generation, settings == null ? 1f : settings.returnSpeed);
        report(ModuleSettings.RETURNING);
    }

    private boolean acceptLayoutChange(DesktopLayout.Change change, long now) {
        if (change == null) {
            geometryChangedAt = 0L;
            return true;
        }
        if (change.transientGeometry) {
            if (geometryChangedAt == 0L) geometryChangedAt = now;
            if (now - geometryChangedAt < GEOMETRY_GRACE_MS) {
                setSuspended(true);
                scheduleStart(START_RETRY_MS);
                return false;
            }
        }
        endInvalidLayout(change.description);
        return true;
    }

    private void endInvalidLayout(String reason) {
        if (layout == null) return;
        HookEntry.log("Physics stopped: " + reason, null);
        endNow();
    }

    private void endNow() {
        DesktopLayout previous = layout;
        if (previous == null) return;
        layout = null;
        geometryChangedAt = 0L;
        returning = false;
        motion.cancel(generation);
        ++generation;
        previous.close();
    }

    private void freezeMotion() {
        setSuspended(true);
        setTracking(false, rotation);
    }

    private void setSuspended(boolean freeze) {
        if (suspended == freeze) return;
        suspended = freeze;
        motion.suspend(freeze);
    }

    private void setTracking(boolean enabled, int screenRotation) {
        if (tracking == enabled && rotation == screenRotation) return;
        tracking = enabled;
        rotation = screenRotation;
        motion.track(enabled, screenRotation, ++epoch);
    }

    private void report(int state) {
        if (state == reported) return;
        reported = state;
        link.report(state);
    }

    @Override public void onSettings(Bundle values) {
        if (closed || !resumed) return;
        try {
            ModuleSettings next = new ModuleSettings(values);
            if (settings != null && layout != null && (next.dock != settings.dock
                    || next.widgets != settings.widgets)) beginReturn();
            settings = next;
            long request = values.getLong(ModuleSettings.TEST);
            pendingTest = handledTest == request ? 0L : request;
            expires = values.getLong(ModuleSettings.TEST_UNTIL);
            motion.configure(settings);
            refresh();
        } catch (Throwable e) {
            failure.disable(e, false);
        }
    }

    @Override public void onRejected(Throwable cause) {
        if (!closed) failure.disable(cause, true);
    }

    @Override public void onShake(long inputEpoch) {
        if (closed || !resumed || settings == null || !settings.enabled) return;
        if (inputEpoch != epoch && (tracking || inputEpoch != epoch - 1)) return;
        if (layout != null) {
            beginReturn();
        } else {
            shakeUntil = SystemClock.elapsedRealtime() + SHAKE_START_WINDOW_MS;
            nextAttempt = 0L;
            refreshSafely();
        }
    }

    @Override public void onSensorAvailability(long inputEpoch, boolean available) {
        if (closed || inputEpoch != epoch || !tracking) return;
        sensorAvailable = available;
        if (layout == null && !hasStartRequest(SystemClock.elapsedRealtime())) {
            report(available ? ModuleSettings.READY : ModuleSettings.NO_SENSOR);
        }
    }

    @Override public void onFrame(long id, float[] offsets, boolean finished) {
        if (layout == null || id != generation || closed) return;
        try {
            if (finished) {
                endNow();
                refresh();
            } else if (!suspended) {
                DesktopLayout.Change change = layout.change(layout.page, rotation);
                if (change == null) {
                    layout.apply(offsets);
                } else if (acceptLayoutChange(change, SystemClock.elapsedRealtime())) {
                    refresh();
                }
            }
        } catch (Throwable e) {
            failure.disable(e, false);
        }
    }

    @Override public void onWorkerFailure(Throwable cause) {
        link.reportFailedWorker();
        if (!closed) failure.disable(cause, false);
    }
}
