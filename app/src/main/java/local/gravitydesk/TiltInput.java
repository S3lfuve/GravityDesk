package local.gravitydesk;

final class TiltInput {
    private static final float G = 9.80665f;

    float gx, gy = G, gz;
    float linearX, linearY, linearZ, gyroSpeed;
    private float impulseX, impulseY;
    private long accelerationTime, gyroTime, gravityTime;
    private long reversalSince;
    private boolean initialized;

    void reset() {
        gx = gz = linearX = linearY = linearZ = gyroSpeed = impulseX = impulseY = 0f;
        gy = G;
        accelerationTime = gyroTime = gravityTime = reversalSince = 0L;
        initialized = false;
    }

    void acceleration(long time, float x, float y, float z) {
        float dt = seconds(time - accelerationTime, .017f);
        accelerationTime = time;
        if (!initialized) {
            initialized = true;
            gx = x;
            gy = y;
            gz = z;
            normalize();
        }
        float magnitude = length(x, y, z);
        if (gravityTime == 0L || time - gravityTime > 200_000_000L) {
            correctWithAccelerometer(time, dt, x, y, z, magnitude);
        }
        linearX = x - gx;
        linearY = y - gy;
        linearZ = z - gz;
        if (time - gyroTime > 200_000_000L) gyroSpeed = 0f;
        float response = PhysicsWorld.clamp((gyroSpeed - .85f) * .26f, 0f, .34f);
        impulseX += .32f * (PhysicsWorld.clamp(response * linearX, -3.4f, 3.4f) - impulseX);
        impulseY += .32f * (PhysicsWorld.clamp(response * linearY, -3.4f, 3.4f) - impulseY);
    }

    private void correctWithAccelerometer(long time, float dt, float x, float y, float z,
            float magnitude) {
        float error = Math.abs(magnitude - G);
        if (error > 2.6f) {
            reversalSince = 0L;
            return;
        }
        float mix = dt / (.24f + dt);
        if (error < .85f && gx * x + gy * y + gz * z < -.93f * G * magnitude) {
            if (reversalSince == 0L) reversalSince = time;
            if (time - reversalSince >= 120_000_000L) mix = 1f;
        } else {
            reversalSince = 0L;
        }
        gx += mix * (x - gx);
        gy += mix * (y - gy);
        gz += mix * (z - gz);
        normalize();
    }

    void gyro(long time, float x, float y, float z) {
        gyroSpeed = length(x, y, z);
        if (initialized && gyroTime != 0L && time - gyroTime < 100_000_000L) {
            float dt = seconds(time - gyroTime, .01f);
            float dx = (z * gy - y * gz) * dt;
            float dy = (x * gz - z * gx) * dt;
            float dz = (y * gx - x * gy) * dt;
            gx += dx;
            gy += dy;
            gz += dz;
            normalize();
        }
        gyroTime = time;
    }

    void gravity(long time, float x, float y, float z) {
        float raw = length(x, y, z);
        if (raw < 6f || raw > 13f) return;
        float mix = initialized ? seconds(time - gravityTime, .01f) : 1f;
        if (initialized && gx * x + gy * y + gz * z > -.94f * G * raw) {
            mix = mix / (.030f + mix);
        } else {
            mix = 1f;
        }
        float norm = G / raw;
        gx += mix * (x * norm - gx);
        gy += mix * (y * norm - gy);
        gz += mix * (z * norm - gz);
        initialized = true;
        gravityTime = time;
        normalize();
    }

    void projection(int rotation, float[] result) {
        float x = (gx + impulseX) / G;
        float y = (gy + impulseY) / G;
        switch (rotation) {
            case 1: result[0] = y; result[1] = x; break;
            case 2: result[0] = x; result[1] = -y; break;
            case 3: result[0] = -y; result[1] = -x; break;
            default: result[0] = -x; result[1] = y; break;
        }
    }

    private void normalize() {
        float length = length(gx, gy, gz);
        if (length < .1f) return;
        float correction = G / length;
        gx *= correction;
        gy *= correction;
        gz *= correction;
    }

    private static float length(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    private static float seconds(long delta, float fallback) {
        return delta > 0 && delta <= 100_000_000L ? delta * 1e-9f : fallback;
    }
}
