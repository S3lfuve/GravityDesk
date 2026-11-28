package local.gravitydesk;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;

final class SettingsLink {
    interface Listener {
        void onSettings(Bundle values);
        void onRejected(Throwable cause);
    }

    static final String TAG = "GravityDesk";
    private final Context context;
    private final ContentResolver resolver;
    private final Handler worker, main;
    private final Listener listener;
    private final Runnable read = this::readSettings;
    private final Runnable verifyAccess = this::verifyAccess;
    private final ContentObserver observer;
    private boolean active, verified, warned;
    private volatile boolean registered;
    private int lastReport;

    SettingsLink(Context context, Handler worker, Handler main, Listener listener) {
        this.context = context;
        resolver = context.getContentResolver();
        this.worker = worker;
        this.main = main;
        this.listener = listener;
        observer = new ContentObserver(worker) {
            @Override public void onChange(boolean selfChange, Uri uri) {
                Runnable task = ModuleSettings.ACCESS.equals(uri) ? verifyAccess : read;
                worker.removeCallbacks(task);
                worker.post(task);
            }
        };
    }

    void resume() {
        worker.post(() -> {
            active = true;
            if (!verified) {
                try {
                    verified = LauncherProfile.matchesInstalled(context) && LauncherProfile.matchesApk();
                    if (!verified) throw new IllegalStateException("Launcher APK pin does not match");
                } catch (Exception e) {
                    sendReport(ModuleSettings.UNSUPPORTED);
                    main.post(() -> listener.onRejected(e));
                    return;
                }
            }
            readSettings();
        });
    }

    void pause() {
        worker.post(() -> {
            active = false;
            worker.removeCallbacks(read);
            if (verified) sendReport(ModuleSettings.PAUSED);
        });
    }

    void close(int finalState) {
        worker.post(() -> {
            active = false;
            worker.removeCallbacks(read);
            worker.removeCallbacks(verifyAccess);
            unregister();
            if (verified && finalState != 0) sendReport(finalState);
        });
    }

    private void unregister() {
        if (!registered) return;
        try {
            resolver.unregisterContentObserver(observer);
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not remove settings observer", e);
        } finally {
            registered = false;
        }
    }

    void reportFailedWorker() {
        new Thread(() -> {
            unregister();
            sendReport(ModuleSettings.ERROR);
        }, "GravityDeskFailure").start();
    }

    void report(int state) { worker.post(() -> sendReport(state)); }

    void acknowledge(long request) {
        worker.post(() -> {
            Bundle values = new Bundle();
            values.putLong(ModuleSettings.TEST, request);
            try {
                resolver.call(ModuleSettings.CONTROL, "ack", null, values);
            } catch (RuntimeException e) {
                Log.w(TAG, "Could not confirm test", e);
            }
        });
    }

    private void readSettings() {
        if (!active || !verified) return;
        try {
            if (!registered) {
                resolver.registerContentObserver(ModuleSettings.CONTROL, false, observer);
                registered = true;
                try {
                    resolver.registerContentObserver(ModuleSettings.ACCESS, false, observer);
                } catch (RuntimeException e) {
                    unregister();
                    throw e;
                }
                verifyAccess();
            }
            Bundle values = resolver.call(ModuleSettings.CONTROL, "settings", null, null);
            if (values == null) throw new IllegalStateException("Settings provider unavailable");
            warned = false;
            main.post(() -> listener.onSettings(values));
        } catch (RuntimeException e) {
            if (!warned) {
                warned = true;
                Log.w(TAG, "Settings provider unavailable", e);
            }
            worker.removeCallbacks(read);
            worker.postDelayed(read, 3_000L);
            main.post(() -> listener.onSettings(Bundle.EMPTY));
        }
    }

    private void verifyAccess() {
        if (!verified || !registered) return;
        try {
            resolver.call(ModuleSettings.ACCESS, "verify", null, null);
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not verify the launcher connection", e);
        }
    }

    private void sendReport(int state) {
        if (lastReport == state && state != ModuleSettings.ERROR) return;
        Bundle values = new Bundle();
        values.putInt(ModuleSettings.STATE, state);
        try {
            if (resolver.call(ModuleSettings.STATUS, "report", null, values) != null) lastReport = state;
        } catch (RuntimeException e) {
            if (!warned) Log.w(TAG, "Could not report launcher state", e);
        }
    }
}
