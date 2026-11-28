package local.gravitydesk;

final class ShakeDetector {
    private static final long MS = 1_000_000L;
    private static final long MIN_INTERVAL = 48 * MS;
    private static final long MAX_INTERVAL = 560 * MS;
    private static final long COOLDOWN = 1_250 * MS;
    private static final long REARM_QUIET = 320 * MS;

    private long first, last, quietSince, cooldownUntil, previousSample, strongTime, vigorousTime;
    private float lastX, lastY, lastZ, baselineX, baselineY, baselineZ, fastX, fastY, fastZ;
    private int pulses;
    private boolean mustRearm, passedValley;

    void reset() {
        clearPattern();
        previousSample = quietSince = 0;
        fastX = fastY = fastZ = 0f;
    }

    private void clearPattern() {
        first = last = strongTime = vigorousTime = 0;
        pulses = 0;
        passedValley = false;
    }

    void rearm(long time) {
        mustRearm = true;
        cooldownUntil = time + COOLDOWN;
        quietSince = 0;
        clearPattern();
    }

    boolean sample(long time, float x, float y, float z, float angularSpeed,
            float threshold, int durationMs) {
        long elapsed = time - previousSample;
        if (previousSample == 0 || elapsed > 300 * MS) {
            reset();
            baselineX = x;
            baselineY = y;
            baselineZ = z;
            previousSample = time;
            return false;
        }
        if (elapsed <= 0) return false;
        previousSample = time;

        float seconds = elapsed * 1e-9f;
        float baselineRate = seconds / (.20f + seconds);
        float fastRate = seconds / (.013f + seconds);
        baselineX += baselineRate * (x - baselineX);
        baselineY += baselineRate * (y - baselineY);
        baselineZ += baselineRate * (z - baselineZ);
        fastX += fastRate * (x - baselineX - fastX);
        fastY += fastRate * (y - baselineY - fastY);
        fastZ += fastRate * (z - baselineZ - fastZ);
        float magnitude = (float) Math.sqrt(fastX * fastX + fastY * fastY + fastZ * fastZ);

        if (mustRearm) {
            if (magnitude > threshold * .57f) quietSince = 0;
            else if (quietSince == 0) quietSince = time;
            if (time < cooldownUntil || quietSince == 0 || time - quietSince < REARM_QUIET) return false;
            mustRearm = false;
        }
        if (last != 0 && time - last > MAX_INTERVAL) clearPattern();
        if (magnitude < threshold * .57f) passedValley = true;
        if (first != 0 && magnitude >= threshold * .78f) {
            long active = Math.min(elapsed, 32 * MS);
            strongTime += active;
            if (magnitude >= threshold * 2.2f) vigorousTime += active;
        }
        if (magnitude <= threshold * .68f) return false;

        float nx = fastX / magnitude;
        float ny = fastY / magnitude;
        float nz = fastZ / magnitude;
        float dot = nx * lastX + ny * lastY + nz * lastZ;
        float cutoff = threshold + Math.min(.75f, Math.max(0f, angularSpeed - 3f) * .13f);
        if (last != 0 && dot < -.38f) cutoff *= .78f;
        if (magnitude < cutoff) return false;
        if (last != 0 && (time - last < MIN_INTERVAL || dot > (passedValley ? .13f : -.23f))) return false;
        if (first == 0) first = time;
        last = time;
        lastX = nx;
        lastY = ny;
        lastZ = nz;
        pulses++;
        passedValley = false;
        boolean vigorous = vigorousTime >= durationMs * MS / 4;
        long minimum = (vigorous ? Math.max(1_200, durationMs * 79 / 100) : durationMs - 130) * MS;
        if (last - first < minimum || pulses < Math.max(5, durationMs / 315)
                || strongTime < durationMs * MS / 6) return false;
        rearm(time);
        return true;
    }
}
