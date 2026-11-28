package local.gravitydesk;

final class PhysicsWorld {
    static final float STEP = 1f / 240f;
    static final int TRANSFORM_SIZE = 3;
    private static final int SOLVER_PASSES = 6;
    private static final float MAX_SPIN = 6f;

    static final class Body {
        final float homeX, homeY, halfWidth, halfHeight, inverseMass;
        float x, y, vx, vy, angle, spin, inverseInertia;
        float cos = 1f, sin, extentX, extentY;
        float releaseX, releaseY, releaseVx, releaseVy, releaseAngle, releaseSpin;

        Body(float left, float top, float right, float bottom, boolean movable, float unit) {
            halfWidth = extentX = (right - left) * .5f;
            halfHeight = extentY = (bottom - top) * .5f;
            homeX = x = left + halfWidth;
            homeY = y = top + halfHeight;
            float mass = clamp(4f * halfWidth * halfHeight / (unit * unit), .55f, 24f);
            inverseMass = movable ? 1f / mass : 0f;
            inverseInertia = 3f * inverseMass / (halfWidth * halfWidth + halfHeight * halfHeight);
        }

        void rotate(float radians) {
            if (angle == radians) return;
            angle = wrap(radians);
            cos = (float) Math.cos(angle);
            sin = (float) Math.sin(angle);
            extentX = Math.abs(cos) * halfWidth + Math.abs(sin) * halfHeight;
            extentY = Math.abs(sin) * halfWidth + Math.abs(cos) * halfHeight;
        }

        private static float wrap(float radians) {
            float pi = (float) Math.PI;
            if (radians > pi) return radians - 2f * pi;
            if (radians < -pi) return radians + 2f * pi;
            return radians;
        }
    }

    private final Body[] bodies;
    private final float left, top, right, bottom, unit, velocityLimit;
    private final Contact contact = new Contact();
    private float quietTime, lastGravityX, lastGravityY, returnTime, returnFrequency;
    private boolean asleep;

    PhysicsWorld(Body[] bodies, float left, float top, float right, float bottom, float unit) {
        this.bodies = bodies;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.unit = unit;
        float smallestHalfExtent = unit;
        float availableRadius = .5f * Math.min(right - left, bottom - top);
        for (Body body : bodies) {
            smallestHalfExtent = Math.min(smallestHalfExtent, Math.min(body.halfWidth, body.halfHeight));
            if (Math.hypot(body.halfWidth, body.halfHeight) > availableRadius) body.inverseInertia = 0f;
        }
        velocityLimit = Math.min(17f * unit, .52f * smallestHalfExtent / STEP);
    }

    void release() {
        int i = 0;
        for (Body body : bodies) {
            if (body.inverseMass > 0f) {
                body.vx = unit * (.28f * ((i * 17 % 9) - 4));
                body.vy = unit * (.16f * ((i * 13 % 7) - 3));
                if (body.inverseInertia > 0f) {
                    float radius = Math.max(body.halfWidth, body.halfHeight);
                    float small = Math.min(1f, .67f * unit / radius);
                    body.spin = (i % 2 == 0 ? 1f : -1f) * (.92f + (i * 7 % 11) * .105f) * small;
                }
            }
            i++;
        }
    }

    boolean isAsleep() { return asleep; }

    boolean shouldWake(float ax, float ay) {
        float dx = ax - lastGravityX;
        float dy = ay - lastGravityY;
        return dx * dx + dy * dy >= .12f * unit * unit;
    }

    boolean step(float ax, float ay, float bounce, float friction) {
        if (asleep) {
            if (!shouldWake(ax, ay)) return false;
            asleep = false;
            quietTime = 0f;
        }
        lastGravityX = ax;
        lastGravityY = ay;
        float drag = 1f / (1f + STEP * (.32f + 1.32f * friction));
        float spinDrag = 1f / (1f + STEP * (.75f + 1.65f * friction));
        for (Body body : bodies) {
            if (body.inverseMass == 0f) continue;
            body.vx = clamp((body.vx + ax * STEP) * drag, -velocityLimit, velocityLimit);
            body.vy = clamp((body.vy + ay * STEP) * drag, -velocityLimit, velocityLimit);
            body.spin = clamp(body.spin * spinDrag, -MAX_SPIN, MAX_SPIN);
            body.x += body.vx * STEP;
            body.y += body.vy * STEP;
            body.rotate(body.angle + body.spin * STEP);
        }
        for (int pass = 0; pass < SOLVER_PASSES; pass++) {
            for (int i = 1; i < bodies.length; i++) {
                Body first = bodies[i];
                for (int j = 0; j < i; j++) {
                    collide(first, bodies[j], bounce, friction);
                }
            }
            for (Body body : bodies) {
                if (body.inverseMass > 0f) walls(body, bounce, friction);
            }
        }

        float fastest = 0f;
        for (Body body : bodies) {
            float spinSpeed = Math.abs(body.spin) * Math.max(body.halfWidth, body.halfHeight);
            fastest = Math.max(fastest, Math.max(spinSpeed, Math.max(Math.abs(body.vx), Math.abs(body.vy))));
        }
        quietTime = fastest < .11f * unit ? quietTime + STEP : 0f;
        if (quietTime >= .48f) {
            asleep = true;
            for (Body body : bodies) body.vx = body.vy = body.spin = 0f;
        }
        return true;
    }

    private void collide(Body a, Body b, float bounce, float friction) {
        float totalMass = a.inverseMass + b.inverseMass;
        if (totalMass == 0f) return;
        float dx = b.x - a.x;
        float dy = b.y - a.y;
        if (Math.abs(dx) >= a.extentX + b.extentX || Math.abs(dy) >= a.extentY + b.extentY) return;
        contact.depth = Float.POSITIVE_INFINITY;
        if (!contact.axis(a, b, dx, dy, a.cos, a.sin, true, a.halfWidth, a.halfHeight)
                || !contact.axis(a, b, dx, dy, -a.sin, a.cos, true, a.halfHeight, a.halfWidth)
                || !contact.axis(a, b, dx, dy, b.cos, b.sin, false, b.halfWidth, b.halfHeight)
                || !contact.axis(a, b, dx, dy, -b.sin, b.cos, false, b.halfHeight, b.halfWidth)) return;

        contact.findPoint(a, b);
        pairImpulse(a, b, bounce, friction, totalMass);
        float correction = Math.max(0f, contact.depth - .002f * unit) * .91f / totalMass;
        a.x -= correction * a.inverseMass * contact.nx;
        a.y -= correction * a.inverseMass * contact.ny;
        b.x += correction * b.inverseMass * contact.nx;
        b.y += correction * b.inverseMass * contact.ny;
    }

    private void pairImpulse(Body a, Body b, float bounce, float friction, float totalMass) {
        float ax = contact.x - a.x, ay = contact.y - a.y;
        float bx = contact.x - b.x, by = contact.y - b.y;
        float nx = contact.nx, ny = contact.ny;
        float rnA = cross(ax, ay, nx, ny), rnB = cross(bx, by, nx, ny);
        float vn = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny + b.spin * rnB - a.spin * rnA;
        if (vn >= 0f) return;

        float restitution = -vn > .65f * unit ? bounce : 0f;
        float normalImpulse = -(1f + restitution) * vn / (totalMass
                + sq(rnA) * a.inverseInertia + sq(rnB) * b.inverseInertia);
        applyImpulse(a, ax, ay, -normalImpulse * nx, -normalImpulse * ny);
        applyImpulse(b, bx, by, normalImpulse * nx, normalImpulse * ny);

        float tx = -ny, ty = nx;
        float rtA = cross(ax, ay, tx, ty), rtB = cross(bx, by, tx, ty);
        float vt = (b.vx - a.vx) * tx + (b.vy - a.vy) * ty + b.spin * rtB - a.spin * rtA;
        float frictionLimit = friction * normalImpulse;
        float tangentImpulse = clamp(-vt / (totalMass + sq(rtA) * a.inverseInertia
                + sq(rtB) * b.inverseInertia), -frictionLimit, frictionLimit);
        applyImpulse(a, ax, ay, -tangentImpulse * tx, -tangentImpulse * ty);
        applyImpulse(b, bx, by, tangentImpulse * tx, tangentImpulse * ty);
    }

    private void walls(Body body, float bounce, float friction) {
        float x = clamp(body.x, left + body.extentX, right - body.extentX);
        float y = clamp(body.y, top + body.extentY, bottom - body.extentY);
        if (body.x != x) wallImpulse(body, Math.copySign(1f, x - body.x), 0f, bounce, friction);
        if (body.y != y) wallImpulse(body, 0f, Math.copySign(1f, y - body.y), bounce, friction);
        body.x = x;
        body.y = y;
    }

    private void wallImpulse(Body body, float nx, float ny, float bounce, float friction) {
        float alongU = -(nx * body.cos + ny * body.sin);
        float alongV = nx * body.sin - ny * body.cos;
        float u = body.halfWidth * supportSign(alongU);
        float v = body.halfHeight * supportSign(alongV);
        float ox = body.cos * u - body.sin * v;
        float oy = body.sin * u + body.cos * v;
        float rn = cross(ox, oy, nx, ny);
        float normalSpeed = body.vx * nx + body.vy * ny + body.spin * rn;
        if (normalSpeed >= 0f) return;

        float restitution = -normalSpeed > .65f * unit ? bounce : 0f;
        float normal = -(1f + restitution) * normalSpeed
                / (body.inverseMass + sq(rn) * body.inverseInertia);
        applyImpulse(body, ox, oy, normal * nx, normal * ny);

        float tx = -ny, ty = nx;
        float rt = cross(ox, oy, tx, ty);
        float limit = normal * friction;
        float tangent = clamp(-(body.vx * tx + body.vy * ty + body.spin * rt)
                / (body.inverseMass + sq(rt) * body.inverseInertia), -limit, limit);
        applyImpulse(body, ox, oy, tangent * tx, tangent * ty);
    }

    private static float supportSign(float value) {
        return clamp(value / .045f, -1f, 1f);
    }

    private static void applyImpulse(Body body, float ox, float oy, float ix, float iy) {
        body.vx += ix * body.inverseMass;
        body.vy += iy * body.inverseMass;
        body.spin += cross(ox, oy, ix, iy) * body.inverseInertia;
    }

    private static final class Contact {
        float depth, nx, ny, x, y, normalRadius, tangentRadius;
        boolean firstIsReference;

        boolean axis(Body a, Body b, float dx, float dy, float ux, float uy,
                boolean first, float normalRadius, float tangentRadius) {
            float distance = dx * ux + dy * uy;
            Body other = first ? b : a;
            float overlap = normalRadius + projectedRadius(other, ux, uy) - Math.abs(distance);
            if (overlap <= 0f) return false;
            if (overlap < depth) {
                depth = overlap;
                float sign = Math.copySign(1f, distance);
                nx = ux * sign;
                ny = uy * sign;
                this.normalRadius = normalRadius;
                this.tangentRadius = tangentRadius;
                firstIsReference = first;
            }
            return true;
        }

        void findPoint(Body a, Body b) {
            Body reference = firstIsReference ? a : b;
            Body incident = firstIsReference ? b : a;
            float normalX = firstIsReference ? nx : -nx;
            float normalY = firstIsReference ? ny : -ny;
            float faceX = reference.x + normalRadius * normalX;
            float faceY = reference.y + normalRadius * normalY;
            float tangentX = -normalY, tangentY = normalX;
            float dotU = normalX * incident.cos + normalY * incident.sin;
            float dotV = -normalX * incident.sin + normalY * incident.cos;
            boolean uFace = Math.abs(dotU) >= Math.abs(dotV);
            float iex = uFace ? incident.cos : -incident.sin;
            float iey = uFace ? incident.sin : incident.cos;
            float facing = -Math.copySign(uFace ? incident.halfWidth : incident.halfHeight,
                    uFace ? dotU : dotV);
            float edgeX = incident.x + iex * facing;
            float edgeY = incident.y + iey * facing;
            float span = uFace ? incident.halfHeight : incident.halfWidth;
            float edgeTx = -iey, edgeTy = iex;
            float center = (edgeX - faceX) * tangentX + (edgeY - faceY) * tangentY;
            float slope = edgeTx * tangentX + edgeTy * tangentY;
            float near = (-tangentRadius - center) / slope;
            float far = (tangentRadius - center) / slope;
            float min = Math.max(-span, Math.min(near, far));
            float max = Math.min(span, Math.max(near, far));
            if (min > max) {
                float tangent = clamp(center, -tangentRadius, tangentRadius);
                x = faceX + tangentX * tangent;
                y = faceY + tangentY * tangent;
                return;
            }
            float normalCenter = (edgeX - faceX) * normalX + (edgeY - faceY) * normalY;
            float normalSlope = edgeTx * normalX + edgeTy * normalY;
            if (normalSlope > .0001f) max = clamp(-normalCenter / normalSlope, min, max);
            else if (normalSlope < -.0001f) min = clamp(-normalCenter / normalSlope, min, max);
            float at = (min + max) * .5f;
            x = edgeX + edgeTx * at;
            y = edgeY + edgeTy * at;
        }
    }

    static float projectedRadius(Body body, float x, float y) {
        return Math.abs(body.cos * x + body.sin * y) * body.halfWidth
                + Math.abs(-body.sin * x + body.cos * y) * body.halfHeight;
    }

    void beginReturn(float speed) {
        returnTime = 0f;
        returnFrequency = 18f * speed;
        for (Body body : bodies) {
            body.releaseX = body.x - body.homeX;
            body.releaseY = body.y - body.homeY;
            float limit = .85f * unit * speed;
            body.releaseVx = clamp(body.vx, -limit, limit);
            body.releaseVy = clamp(body.vy, -limit, limit);
            body.releaseAngle = body.angle;
            body.releaseSpin = clamp(body.spin, -1.6f, 1.6f);
        }
    }

    boolean advanceReturn(float dt) {
        returnTime += dt;
        if (returnTime * returnFrequency >= 12.5f) {
            for (Body body : bodies) {
                body.x = body.homeX;
                body.y = body.homeY;
                body.rotate(0f);
            }
            return true;
        }
        float damping = .78f * returnFrequency;
        float rate = .626f * returnFrequency;
        float decay = (float) Math.exp(-damping * returnTime);
        float cos = (float) Math.cos(rate * returnTime);
        float sin = (float) Math.sin(rate * returnTime) / rate;
        for (Body body : bodies) {
            body.x = body.homeX + decay * (body.releaseX * cos
                    + (body.releaseVx + damping * body.releaseX) * sin);
            body.y = body.homeY + decay * (body.releaseY * cos
                    + (body.releaseVy + damping * body.releaseY) * sin);
            body.rotate(decay * (body.releaseAngle * cos
                    + (body.releaseSpin + damping * body.releaseAngle) * sin));
        }
        return false;
    }

    void offsets(float[] out) {
        for (int i = 0; i < bodies.length; i++) {
            Body body = bodies[i];
            int index = i * TRANSFORM_SIZE;
            out[index] = body.x - body.homeX;
            out[index + 1] = body.y - body.homeY;
            out[index + 2] = body.angle;
        }
    }

    private static float cross(float ax, float ay, float bx, float by) { return ax * by - ay * bx; }
    private static float sq(float x) { return x * x; }

    static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
