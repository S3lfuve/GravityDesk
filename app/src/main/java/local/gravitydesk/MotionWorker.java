package local.gravitydesk;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.util.Log;
import android.view.Choreographer;

final class MotionWorker implements SensorEventListener {
    interface Listener {
        void onShake(long epoch);
        void onSensorAvailability(long epoch, boolean available);
        void onFrame(long generation, float[] offsets, boolean finished);
        void onWorkerFailure(Throwable cause);
    }

    private static final float GRAVITY = 12.3f;
    private static final long RENDER_PERIOD = 1_000_000_000L / 120;
    private final Handler main, worker;
    private final HandlerThread thread;
    private final SensorManager sensors;
    private final Sensor accelerometer, gyroscope, gravitySensor;
    private final Listener listener;
    private final ShakeDetector detector = new ShakeDetector();
    private final ShakeDetector wristDetector = new ShakeDetector();
    private final TiltInput tilt = new TiltInput();
    private final float[] projected = new float[2];
    private final Object frameLock = new Object();

    private long generation, trackingEpoch, lastFrame, nextFrame;
    private int rotation, sensorMode, lastRenderedSize;
    private boolean frameScheduled, returning, suspended, tracking, sensorAvailable;
    private boolean firstAcceleration, firstGyro;
    private float accumulator, unit;
    private ModuleSettings settings;
    private PhysicsWorld world;
    private Choreographer choreographer;
    private final Choreographer.FrameCallback frame = this::runFrame;

    private float[] writing, ready, reading;
    private boolean posted, readyFinished;
    private long readyGeneration;

    MotionWorker(Context context, Handler main, Listener listener) {
        this.main = main;
        this.listener = listener;
        sensors = context.getSystemService(SensorManager.class);
        accelerometer = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        gyroscope = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        gravitySensor = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_GRAVITY);
        thread = new HandlerThread("GravityDeskMotion", Process.THREAD_PRIORITY_DISPLAY);
        thread.setUncaughtExceptionHandler((ignored, e) -> {
            if (sensors != null) {
                try { sensors.unregisterListener(this); } catch (RuntimeException ignoredError) {}
            }
            main.post(() -> listener.onWorkerFailure(e));
        });
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    Handler handler() { return worker; }

    void configure(ModuleSettings next) {
        worker.post(() -> settings = next);
    }

    void track(boolean enabled, int screenRotation, long epoch) {
        worker.post(() -> {
            if (tracking != enabled || rotation != screenRotation) {
                if (world == null || rotation != screenRotation) tilt.reset();
                detector.reset();
                wristDetector.reset();
            }
            tracking = enabled;
            rotation = screenRotation;
            trackingEpoch = epoch;
            registerSensors();
            if (enabled) {
                boolean available = sensorAvailable;
                main.post(() -> listener.onSensorAvailability(epoch, available));
            }
        });
    }

    void start(long id, PhysicsWorld next, int size, float scale) {
        worker.post(() -> {
            clearWorld();
            world = next;
            unit = scale;
            generation = id;
            lastRenderedSize = size;
            writing = new float[size * PhysicsWorld.TRANSFORM_SIZE];
            world.release();
            registerSensors();
            requestFrame();
        });
    }

    void restore(long id, float speed) {
        worker.post(() -> {
            if (world == null || generation != id || returning) return;
            returning = true;
            lastFrame = nextFrame = 0L;
            world.beginReturn(speed);
            requestFrame();
        });
    }

    void suspend(boolean freeze) {
        worker.post(() -> {
            if (suspended == freeze) return;
            suspended = freeze;
            lastFrame = nextFrame = 0L;
            if (freeze) {
                if (frameScheduled && choreographer != null) choreographer.removeFrameCallback(frame);
                frameScheduled = false;
            } else if (world != null) {
                requestFrame();
            }
        });
    }

    void cancel(long id) {
        worker.post(() -> {
            if (generation != id) return;
            clearWorld();
            registerSensors();
        });
    }

    void shutdown() {
        worker.post(() -> {
            try {
                tracking = false;
                clearWorld();
                registerSensors();
            } finally {
                thread.quitSafely();
            }
        });
    }

    private void registerSensors() {
        if (sensors == null) return;
        int mode = !tracking ? 0 : world != null ? 2 : 1;
        if (mode == sensorMode) return;
        int previousMode = sensorMode;
        sensorMode = mode;
        if (mode == 0) {
            sensors.unregisterListener(this);
            sensorAvailable = false;
        } else if (previousMode == 0) {
            firstAcceleration = firstGyro = true;
            boolean acceleration = accelerometer != null
                    && sensors.registerListener(this, accelerometer, 8_333, 0, worker);
            boolean angular = gyroscope != null
                    && sensors.registerListener(this, gyroscope, 10_000, 0, worker);
            sensorAvailable = acceleration || angular;
        }

        if (gravitySensor != null) {
            if (mode == 2) sensors.registerListener(this, gravitySensor, 10_000, 0, worker);
            else if (mode == 1 && previousMode == 2) sensors.unregisterListener(this, gravitySensor);
        }
        Log.d(SettingsLink.TAG, "Motion sensors mode=" + mode + ", available=" + sensorAvailable);
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (!tracking || !finite(event.values)) return;
        float x = event.values[0], y = event.values[1], z = event.values[2];
        switch (event.sensor.getType()) {
            case Sensor.TYPE_ACCELEROMETER:
                if (firstAcceleration) {
                    firstAcceleration = false;
                    Log.d(SettingsLink.TAG, "Accelerometer samples received");
                }
                tilt.acceleration(event.timestamp, x, y, z);
                if (settings != null && detector.sample(event.timestamp, x, y, z,
                        tilt.gyroSpeed, settings.threshold, settings.duration)) {
                    shakeDetected(event.timestamp, "accelerometer");
                }
                break;
            case Sensor.TYPE_GYROSCOPE:
                if (firstGyro) {
                    firstGyro = false;
                    Log.d(SettingsLink.TAG, "Gyroscope samples received");
                }
                tilt.gyro(event.timestamp, x, y, z);
                if (settings != null && wristDetector.sample(event.timestamp, x, y, z,
                        0f, settings.wristThreshold, settings.duration)) {
                    shakeDetected(event.timestamp, "gyroscope");
                }
                break;
            case Sensor.TYPE_GRAVITY: tilt.gravity(event.timestamp, x, y, z); break;
            default: return;
        }
        if (world != null && world.isAsleep() && !returning && !frameScheduled && settings != null) {
            tilt.projection(rotation, projected);
            float gravity = GRAVITY * unit * settings.gravity;
            if (world.shouldWake(projected[0] * gravity, projected[1] * gravity)) {
                lastFrame = nextFrame = 0L;
                requestFrame();
            }
        }
    }

    private void shakeDetected(long time, String sensor) {
        detector.rearm(time);
        wristDetector.rearm(time);
        HookEntry.log("Sustained shake detected via " + sensor, null);
        long epoch = trackingEpoch;
        main.post(() -> listener.onShake(epoch));
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private static boolean finite(float[] vector) {
        return vector.length >= 3 && Float.isFinite(vector[0]) && Float.isFinite(vector[1])
                && Float.isFinite(vector[2]);
    }

    private void requestFrame() {
        if (suspended || frameScheduled) return;
        if (choreographer == null) choreographer = Choreographer.getInstance();
        frameScheduled = true;
        choreographer.postFrameCallback(frame);
    }

    private void runFrame(long time) {
        frameScheduled = false;
        if (suspended || world == null || settings == null) return;
        if (nextFrame != 0L && time < nextFrame - 650_000L) {
            requestFrame();
            return;
        }
        if (nextFrame == 0L || time - nextFrame > 4 * RENDER_PERIOD) nextFrame = time;
        nextFrame += RENDER_PERIOD;
        float elapsed = lastFrame == 0L ? (float) (RENDER_PERIOD * 1e-9)
                : PhysicsWorld.clamp((time - lastFrame) * 1e-9f, 0f, .050f);
        lastFrame = time;
        if (returning) {
            boolean done = world.advanceReturn(elapsed);
            publish(done);
            if (done) {
                clearWorld();
                registerSensors();
                return;
            }
        } else {
            tilt.projection(rotation, projected);
            float acceleration = GRAVITY * unit * settings.gravity;
            accumulator += elapsed;
            boolean changed = false;
            while (accumulator >= PhysicsWorld.STEP) {
                changed |= world.step(projected[0] * acceleration, projected[1] * acceleration,
                        settings.bounce, settings.friction);
                accumulator -= PhysicsWorld.STEP;
            }
            if (changed) publish(false);
        }
        if (returning || !world.isAsleep()) requestFrame();
    }

    private void publish(boolean finished) {
        world.offsets(writing);
        boolean notify;
        synchronized (frameLock) {
            float[] old = ready;
            ready = writing;
            readyFinished = finished;
            readyGeneration = generation;
            writing = old != null && old.length == lastRenderedSize * PhysicsWorld.TRANSFORM_SIZE
                    ? old : new float[lastRenderedSize * PhysicsWorld.TRANSFORM_SIZE];
            notify = !posted;
            posted = true;
        }
        if (notify) main.post(this::deliver);
    }

    private void deliver() {
        long id;
        boolean finished;
        synchronized (frameLock) {
            if (!posted) return;
            float[] frameData = ready;
            ready = reading;
            reading = frameData;
            id = readyGeneration;
            finished = readyFinished;
            posted = false;
        }
        listener.onFrame(id, reading, finished);
    }

    private void clearWorld() {
        if (frameScheduled && choreographer != null) choreographer.removeFrameCallback(frame);
        world = null;
        writing = null;
        generation = lastFrame = nextFrame = 0L;
        returning = frameScheduled = false;
        accumulator = 0f;
    }
}
