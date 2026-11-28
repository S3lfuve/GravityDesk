package local.gravitydesk;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;

final class ModuleSettings {
    static final Uri CONTROL = Uri.parse("content://local.gravitydesk.settings/control");
    static final Uri ACCESS = Uri.parse("content://local.gravitydesk.settings/access");
    static final Uri STATUS = Uri.parse("content://local.gravitydesk.settings/status");
    static final String ENABLED = "enabled";
    static final String SENSITIVITY = "sensitivity";
    static final String DURATION = "duration";
    static final String GRAVITY = "gravity";
    static final String BOUNCE = "bounce";
    static final String FRICTION = "friction";
    static final String RETURN_SPEED = "returnSpeed";
    static final String WIDGETS = "widgets";
    static final String DOCK = "dock";
    static final String TEST = "test";
    static final String TEST_UNTIL = "testUntil";
    static final String STATE = "state";
    static final String TIME = "time";

    static final int PAUSED = 1, READY = 2, ACTIVE = 3, RETURNING = 4,
            DISABLED = 5, NO_SENSOR = 6, NO_ITEMS = 7, ERROR = 8, UNSUPPORTED = 9;

    static final boolean DEFAULT_ENABLED = false;
    static final boolean DEFAULT_WIDGETS = true;
    static final boolean DEFAULT_DOCK = true;
    static final int DEFAULT_SENSITIVITY = 55;
    static final int DEFAULT_DURATION = 3000;
    static final int DEFAULT_GRAVITY = 100;
    static final int DEFAULT_BOUNCE = 34;
    static final int DEFAULT_FRICTION = 40;
    static final int DEFAULT_RETURN_SPEED = 100;

    final boolean enabled, widgets, dock;
    final float threshold, wristThreshold, gravity, bounce, friction, returnSpeed;
    final int duration;

    ModuleSettings(Bundle values) {
        enabled = values.getBoolean(ENABLED, DEFAULT_ENABLED);
        widgets = values.getBoolean(WIDGETS, DEFAULT_WIDGETS);
        dock = values.getBoolean(DOCK, DEFAULT_DOCK);
        int sensitivity = range(values.getInt(SENSITIVITY, DEFAULT_SENSITIVITY), 0, 100);
        threshold = 9.3f - .068f * sensitivity;
        wristThreshold = 4.65f - .028f * sensitivity;
        duration = range(values.getInt(DURATION, DEFAULT_DURATION), 1500, 5000);
        gravity = range(values.getInt(GRAVITY, DEFAULT_GRAVITY), 40, 180) / 100f;
        bounce = range(values.getInt(BOUNCE, DEFAULT_BOUNCE), 0, 65) / 100f;
        friction = range(values.getInt(FRICTION, DEFAULT_FRICTION), 5, 85) / 100f;
        returnSpeed = range(values.getInt(RETURN_SPEED, DEFAULT_RETURN_SPEED), 60, 175) / 100f;
    }

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("gravity-desk", Context.MODE_PRIVATE);
    }

    static Bundle read(Context context) {
        SharedPreferences prefs = preferences(context);
        Bundle out = new Bundle();
        out.putBoolean(ENABLED, prefs.getBoolean(ENABLED, DEFAULT_ENABLED));
        out.putBoolean(WIDGETS, prefs.getBoolean(WIDGETS, DEFAULT_WIDGETS));
        out.putBoolean(DOCK, prefs.getBoolean(DOCK, DEFAULT_DOCK));
        out.putInt(SENSITIVITY, prefs.getInt(SENSITIVITY, DEFAULT_SENSITIVITY));
        out.putInt(DURATION, prefs.getInt(DURATION, DEFAULT_DURATION));
        out.putInt(GRAVITY, prefs.getInt(GRAVITY, DEFAULT_GRAVITY));
        out.putInt(BOUNCE, prefs.getInt(BOUNCE, DEFAULT_BOUNCE));
        out.putInt(FRICTION, prefs.getInt(FRICTION, DEFAULT_FRICTION));
        out.putInt(RETURN_SPEED, prefs.getInt(RETURN_SPEED, DEFAULT_RETURN_SPEED));
        return out;
    }

    private static int range(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
