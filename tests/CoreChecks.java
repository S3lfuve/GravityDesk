package local.gravitydesk;

import java.util.Random;

public final class CoreChecks {
    public static void main(String[] args) {
        bounceAndReverseGravity();
        collisionsAndStaticWidgets();
        rotatingContacts();
        denseGrid();
        springRestoresExactOffsets();
        shakes();
        naturalShakes();
        quickWristShakes();
        desktopInput();
        tilt();
        System.out.println("PASS: gravity, walls, contacts, widgets, dense grid, spring, shake and tilt");
    }

    private static void bounceAndReverseGravity() {
        PhysicsWorld.Body item = box(90, 120, 60, 68, true);
        PhysicsWorld world = new PhysicsWorld(new PhysicsWorld.Body[]{item}, 0, 0, 600, 930, 100);
        boolean bounced = false;
        for (int i = 0; i < 1000; i++) {
            world.step(0, 1100, .42f, .35f);
            bounded(item, 600, 930);
            if (item.vy < -80f) bounced = true;
        }
        check(bounced, "falling icon bounces off bottom");
        check(world.isAsleep(), "icon comes to rest");
        check(Math.abs(item.y - (930 - item.halfHeight)) < .01f, "rests on bottom");
        for (int i = 0; i < 1000; i++) world.step(0, -1100, .35f, .45f);
        check(Math.abs(item.y - item.halfHeight) < .01f, "inverted phone sends icon to top");
    }

    private static void collisionsAndStaticWidgets() {
        PhysicsWorld.Body app = box(25, 390, 52, 56, true);
        PhysicsWorld.Body widget = box(235, 340, 290, 180, true);
        PhysicsWorld.Body obstacle = box(560, 275, 170, 240, false);
        PhysicsWorld world = new PhysicsWorld(new PhysicsWorld.Body[]{app, widget, obstacle},
                0, 0, 870, 900, 100);
        app.vx = 1_000f;
        boolean appBounced = false;
        for (int i = 0; i < 210; i++) {
            world.step(0, 0, .45f, .25f);
            if (app.vx < -15f) appBounced = true;
            check(overlap(app, widget) < .35f, "icon cannot tunnel through a widget");
        }
        check(appBounced && widget.x > widget.homeX, "contact transfers energy to the widget");
        for (int i = 0; i < 350; i++) {
            world.step(1_450, 0, .51f, .36f);
            check(overlap(widget, obstacle) < .25f, "stationary widget remains solid");
        }
        check(obstacle.x == obstacle.homeX && obstacle.y == obstacle.homeY,
                "disabled widget stays in its position");
        check(widget.halfWidth == 145f && widget.halfHeight == 90f,
                "large widget keeps dimensions as a single body");
    }

    private static void rotatingContacts() {
        PhysicsWorld.Body icon = box(25, 198, 52, 56, true);
        PhysicsWorld.Body widget = box(180, 238, 203, 140, true);
        PhysicsWorld world = new PhysicsWorld(new PhysicsWorld.Body[]{icon, widget}, 0, 0, 800, 670, 100);
        icon.vx = 1_050f;
        boolean spun = false;
        for (int i = 0; i < 190; i++) {
            world.step(0f, 0f, .45f, .38f);
            if (Math.abs(icon.angle) > .25f && Math.abs(widget.angle) > .07f) spun = true;
            check(overlap(icon, widget) < 2f, "rotating corner contacts remain solid");
            bounded(icon, 800, 670);
            bounded(widget, 800, 670);
        }
        check(spun, "off-center contacts transfer angular momentum");
    }

    private static void denseGrid() {
        PhysicsWorld.Body[] bodies = new PhysicsWorld.Body[28];
        for (int i = 0; i < bodies.length; i++) {
            int column = i % 4;
            int row = i / 4;
            bodies[i] = box(45 + column * 126, 55 + row * 135, 88, 105, true);
        }
        PhysicsWorld world = new PhysicsWorld(bodies, 0, 0, 575, 1030, 110);
        world.release();
        Random random = new Random(915);
        float gx = 0, gy = 1100;
        long start = System.nanoTime();
        for (int i = 0; i < 5_500; i++) {
            if (i % 180 == 0) {
                gx = random.nextFloat() * 2400f - 1200f;
                gy = random.nextFloat() * 2400f - 1200f;
            }
            world.step(gx, gy, .34f, .40f);
            for (PhysicsWorld.Body body : bodies) bounded(body, 575, 1030);
            for (int j = 1; j < bodies.length; j++) {
                for (int k = 0; k < j; k++) {
                    check(overlap(bodies[j], bodies[k]) < 7.5f, "crowded stack stays separated");
                }
            }
        }
        float perStep = (System.nanoTime() - start) / 5_500f * 1e-6f;
        check(perStep < 4.16f, "dense simulation meets its 240 Hz step budget");
        System.out.printf(java.util.Locale.ROOT, "28 bodies, contacts + assertions %.3f ms/step%n", perStep);
    }

    private static void springRestoresExactOffsets() {
        PhysicsWorld.Body first = box(50, 50, 70, 70, true);
        PhysicsWorld.Body second = box(180, 80, 200, 280, true);
        PhysicsWorld world = new PhysicsWorld(new PhysicsWorld.Body[]{first, second}, 0, 0, 630, 1040, 100);
        for (int i = 0; i < 235; i++) world.step(450, 1400, .3f, .4f);
        float x = first.x;
        float y = first.y;
        first.rotate(1.5f);
        world.beginReturn(.88f);
        check(!world.advanceReturn(1f / 120), "return spans multiple frames");
        check(Math.hypot(first.x - x, first.y - y) < 20.0, "spring begins continuously");
        for (int i = 0; i < 140; i++) world.advanceReturn(1f / 120);
        float[] offsets = new float[2 * PhysicsWorld.TRANSFORM_SIZE];
        world.offsets(offsets);
        for (float value : offsets) check(value == 0f, "return reaches exactly zero displacement");
    }

    private static void shakes() {
        ShakeDetector detector = new ShakeDetector();
        long start = 1_000_000_000L;
        for (int i = 0; i < 500; i++) {
            float walk = (float) (4.2 * Math.sin(i * .22));
            check(!detector.sample(start + i * 16_000_000L, walk, walk * .42f,
                    i == 66 ? 22f : 0f, 2.8f, 11.8f, 3000), "walking and one bump fail");
        }
        int first = -1;
        start += 9_000_000_000L;
        for (int i = 0; i < 430; i++) {
            float x = (float) (19 * Math.sin(i * .016 * 2 * Math.PI * 3.2));
            if (detector.sample(start + i * 16_000_000L, x, 1f, 0f, 1f, 11.8f, 3000)) {
                check(first == -1, "continuous shaking cannot toggle twice");
                first = i;
            }
        }
        check(first * 16 >= 2800 && first * 16 < 3550, "sustained shake lasts about three seconds");
        start += 430 * 16_000_000L;
        for (int i = 0; i < 55; i++) detector.sample(start + i * 16_000_000L, 0, 0, 0, 0, 11.8f, 3000);
        start += 55 * 16_000_000L;
        int repeats = 0;
        for (int i = 0; i < 205; i++) {
            float x = (float) (18 * Math.sin(i * .016 * 2 * Math.PI * 4));
            if (detector.sample(start + i * 16_000_000L, x, 0, 0, 1f, 9.5f, 1800)) repeats++;
        }
        check(repeats == 1, "second shake rearms detector at configured duration");
    }

    private static void naturalShakes() {
        ShakeDetector detector = new ShakeDetector();
        long time = 1_000_000_000L;
        for (int i = 0; i < 500; i++) {
            float tilt = (float) Math.sin(i * .018) * 1.3f;
            float bump = i % 42 < 3 ? 8.8f : 0f;
            float x = 9.81f * (float) Math.sin(tilt);
            float y = 9.81f * (float) Math.cos(tilt) + bump;
            check(!detector.sample(time, x, y, 0f, 2.8f, 5.56f, 3000),
                    "ordinary turning and repeated sharp footsteps fail");
            time += 12_500_000L;
        }
        int hit = 0;
        double phase = 0;
        for (int i = 0; i < 268; i++) {
            phase += .0125 * 2 * Math.PI * (2.5 + .43 * Math.cos(i*.03));
            float wave = (float) Math.sin(phase);
            float amplitude = i < 15 ? 8.8f : (i > 117 && i < 131) ? 8f : 12.1f;
            float x = amplitude * wave * (float) Math.cos(i * .004);
            float z = amplitude * wave * (float) Math.sin(i * .004);
            if (detector.sample(time, x, 9.81f + .18f * x, z, 3.6f, 5.56f, 3000)) hit++;
            time += 12_500_000L;
        }
        check(hit == 1, "moderate irregular shake with a changing axis triggers in about 3 seconds");
    }

    private static void quickWristShakes() {
        ShakeDetector wrist = new ShakeDetector();
        long time = 1_000_000_000L;
        for (int i = 0; i < 400; i++) {
            float slowTwist = (float) (2.6 * Math.sin(i * .044));
            check(!wrist.sample(time, slowTwist, -.64f * slowTwist, .2f, 0f, 3.11f, 3000),
                    "slow repeated hand turns fail");
            time += 15_000_000L;
        }
        int first = -1;
        for (int i = 0; i < 370; i++) {
            double phase = i * .015 * 2 * Math.PI * 6.2 + .12 * Math.sin(i * .13);
            float x = (float) (19.2 * Math.sin(phase));
            if (wrist.sample(time, x, -.78f * x, -.21f * x, 0f, 3.11f, 3000)) {
                check(first < 0, "a sustained wrist shake cannot toggle twice");
                first = i;
            }
            time += 15_000_000L;
        }
        check(first * 15 >= 2250 && first * 15 <= 2990, "fast angular shake activates");
    }

    private static void desktopInput() {
        DesktopTouch input = new DesktopTouch(10f);
        input.down(1000, 10f, 10f, false);
        check(input.blocksActivation(1300), "a recent touch delays an incoming activation");
        check(!input.blocksActivation(1510), "a missing up event cannot block a later shake");

        input.down(2000, 20f, 20f, true);
        check(input.consumes(), "the effect owns the touch without returning yet");
        check(input.up(2150, 22f, 23f), "a short one-finger tap returns the icons");

        input.down(3000, 30f, 30f, true);
        input.move(3070, 30f, 30f, 3);
        input.move(3100, 30f, 65f, 3);
        check(!input.up(3200, 30f, 80f), "three-finger screenshot does not return the icons");

        input.down(4000, 3f, 4f, true);
        input.reset();
        check(!input.up(4190, 3f, 4f), "a cancelled gesture cannot return the icons");
    }

    private static void tilt() {
        TiltInput input = new TiltInput();
        float[] xy = new float[2];
        long time = 1_000_000_000L;
        input.acceleration(time, 0, 9.80665f, 0);
        input.projection(0, xy);
        check(xy[1] > .99f, "upright phone points down");
        input.projection(1, xy);
        check(xy[0] > .99f && Math.abs(xy[1]) < .01f, "90-degree display transform");
        input.projection(2, xy);
        check(xy[1] < -.99f, "180-degree display transform");
        input.projection(3, xy);
        check(xy[0] < -.99f && Math.abs(xy[1]) < .01f, "270-degree display transform");
        for (int i = 1; i <= 100; i++) {
            input.gyro(time + i * 10_000_000L, 0, 0, (float) Math.PI);
        }
        input.projection(0, xy);
        check(xy[1] < -.99f, "gyroscope follows an inversion");
        input.reset();
        input.gravity(time, 0, 0, 9.80665f);
        input.projection(0, xy);
        check(Math.abs(xy[0]) + Math.abs(xy[1]) < .01f, "face-up phone has no lateral gravity");
        input.reset();
        input.acceleration(time, 0, 9.80665f, 0);
        for (int i = 1; i < 60; i++) {
            input.acceleration(time + i * 16_000_000L, 0, -9.80665f, 0);
        }
        input.projection(0, xy);
        check(xy[1] < -.95f, "accelerometer-only inversion converges");
    }

    private static PhysicsWorld.Body box(float x, float y, float w, float h, boolean moving) {
        return new PhysicsWorld.Body(x, y, x + w, y + h, moving, 100);
    }

    private static float overlap(PhysicsWorld.Body a, PhysicsWorld.Body b) {
        float min = Math.min(Math.min(overlapAxis(a, b, a.cos, a.sin), overlapAxis(a, b, -a.sin, a.cos)),
                Math.min(overlapAxis(a, b, b.cos, b.sin), overlapAxis(a, b, -b.sin, b.cos)));
        return Math.max(0f, min);
    }

    private static float overlapAxis(PhysicsWorld.Body a, PhysicsWorld.Body b, float x, float y) {
        return PhysicsWorld.projectedRadius(a, x, y) + PhysicsWorld.projectedRadius(b, x, y)
                - Math.abs((b.x - a.x) * x + (b.y - a.y) * y);
    }

    private static void bounded(PhysicsWorld.Body body, float right, float bottom) {
        check(Float.isFinite(body.x) && Float.isFinite(body.y), "finite coordinates");
        check(body.x >= body.extentX - .01f && body.x <= right - body.extentX + .01f
                && body.y >= body.extentY - .01f && body.y <= bottom - body.extentY + .01f,
                "body stays within the desktop");
    }

    private static void check(boolean test, String description) {
        if (!test) throw new AssertionError(description);
    }
}
