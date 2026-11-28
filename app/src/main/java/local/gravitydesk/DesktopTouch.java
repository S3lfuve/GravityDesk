package local.gravitydesk;

final class DesktopTouch {
    private static final long TAP_LIMIT_MS = 400L;
    private static final long INPUT_TIMEOUT_MS = 500L;

    private final float slopSquared;
    private long downTime, lastEvent;
    private float downX, downY;
    private boolean pressed, consumes, tap;

    DesktopTouch(float slop) {
        slopSquared = slop * slop;
    }

    boolean consumes() { return consumes; }

    boolean blocksActivation(long now) {
        return pressed && now - lastEvent < INPUT_TIMEOUT_MS;
    }

    void down(long time, float x, float y, boolean effectActive) {
        pressed = true;
        consumes = effectActive;
        tap = effectActive;
        downTime = lastEvent = time;
        downX = x;
        downY = y;
    }

    void move(long time, float x, float y, int pointerCount) {
        lastEvent = time;
        float dx = x - downX;
        float dy = y - downY;
        if (pointerCount != 1 || dx * dx + dy * dy > slopSquared) tap = false;
    }

    boolean up(long time, float x, float y) {
        move(time, x, y, 1);
        boolean returnToGrid = pressed && tap && time - downTime <= TAP_LIMIT_MS;
        reset();
        return returnToGrid;
    }

    void reset() {
        pressed = consumes = tap = false;
    }
}
