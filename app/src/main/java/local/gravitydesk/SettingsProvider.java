package local.gravitydesk;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;

public final class SettingsProvider extends ContentProvider {
    private static long pending, expires, stateTime;
    private static int state;
    private static long accessRequest, accessConfirmed;

    @Override public boolean onCreate() { return true; }

    static synchronized long requestAccess() {
        accessRequest = SystemClock.elapsedRealtimeNanos();
        return accessRequest;
    }

    static synchronized void cancelAccess(long request) {
        if (accessRequest == request) accessRequest = 0L;
    }

    static synchronized boolean accessConfirmed(long request) {
        return request != 0L && accessConfirmed >= request;
    }

    private static synchronized boolean confirmAccess() {
        if (accessRequest == 0L) return false;
        accessConfirmed = accessRequest;
        accessRequest = 0L;
        return true;
    }

    static synchronized long queueTest() {
        pending = SystemClock.elapsedRealtimeNanos();
        expires = SystemClock.elapsedRealtime() + 15_000L;
        return pending;
    }

    static synchronized void cancelTest(long request) {
        if (pending == request) pending = expires = 0;
    }

    static synchronized Bundle currentStatus() {
        Bundle values = new Bundle();
        values.putInt(ModuleSettings.STATE, state);
        values.putLong(ModuleSettings.TIME, stateTime);
        values.putLong(ModuleSettings.TEST, pending != 0
                && expires > SystemClock.elapsedRealtime() ? pending : 0);
        return values;
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        verifyLauncher();
        switch (method) {
            case "verify":
                if (confirmAccess()) notifyStatus();
                return Bundle.EMPTY;
            case "settings":
                Bundle values = ModuleSettings.read(getContext());
                synchronized (SettingsProvider.class) {
                    if (expires > SystemClock.elapsedRealtime()) {
                        values.putLong(ModuleSettings.TEST, pending);
                        values.putLong(ModuleSettings.TEST_UNTIL, expires);
                    }
                }
                return values;
            case "report":
                if (extras == null) throw new IllegalArgumentException("Missing state");
                int newState = extras.getInt(ModuleSettings.STATE);
                if (newState < ModuleSettings.PAUSED || newState > ModuleSettings.UNSUPPORTED) {
                    throw new IllegalArgumentException("Unknown state");
                }
                synchronized (SettingsProvider.class) {
                    state = newState;
                    stateTime = SystemClock.elapsedRealtime();
                }
                notifyStatus();
                return Bundle.EMPTY;
            case "ack":
                if (extras == null) throw new IllegalArgumentException("Missing request");
                cancelTest(extras.getLong(ModuleSettings.TEST));
                notifyStatus();
                return Bundle.EMPTY;
            default:
                throw new IllegalArgumentException("Unknown method");
        }
    }

    private void verifyLauncher() {
        int uid = Binder.getCallingUid();
        if (uid == Process.myUid() || !LauncherProfile.PACKAGE.equals(getCallingPackage())) {
            throw new SecurityException("Launcher process required");
        }
        long identity = Binder.clearCallingIdentity();
        try {
            int launcherUid = getContext().getPackageManager()
                    .getApplicationInfo(LauncherProfile.PACKAGE, 0).uid;
            if (launcherUid != uid) throw new SecurityException("Launcher UID required");
        } catch (PackageManager.NameNotFoundException e) {
            throw new SecurityException("Launcher unavailable", e);
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    private void notifyStatus() {
        long identity = Binder.clearCallingIdentity();
        try {
            getContext().getContentResolver().notifyChange(ModuleSettings.STATUS, null, 0);
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
            String[] selectionArgs, String sortOrder) { throw new UnsupportedOperationException(); }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection,
            String[] args) { throw new UnsupportedOperationException(); }
}
