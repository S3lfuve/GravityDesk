package local.gravitydesk;

import android.appwidget.AppWidgetHostView;
import android.graphics.Insets;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.Layout;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;

final class DesktopLayout {
    private static final int MAX_BODIES = 144;

    enum Change {
        WORKSPACE("workspace or orientation changed", false),
        LAYER("drag-layer geometry changed", true),
        PAGE("page geometry changed", true),
        DOCK("dock geometry changed", true),
        ELEMENT("launcher changed an element", false),
        CLIP("launcher changed clipping", true);

        final String description;
        final boolean transientGeometry;

        Change(String description, boolean transientGeometry) {
            this.description = description;
            this.transientGeometry = transientGeometry;
        }
    }

    final ViewGroup page;
    private final ViewGroup root, dock;
    private final Anchor rootAnchor, pageAnchor, dockAnchor;
    private final int rotation;
    private final Element[] elements;
    private final ClipState[] clips;
    private final PhysicsWorld.Body[] shapes;
    private final RectF bounds;
    private final float unit;
    private final int[] point = new int[2];
    private boolean open;

    private DesktopLayout(ViewGroup root, ViewGroup page, ViewGroup dock, int rotation,
            RectF bounds, float unit, ArrayList<Element> elements, ClipState[] clips) {
        this.root = root;
        this.page = page;
        this.dock = dock;
        this.rotation = rotation;
        this.bounds = bounds;
        this.unit = unit;
        this.elements = elements.toArray(new Element[0]);
        this.clips = clips;
        shapes = new PhysicsWorld.Body[this.elements.length];
        for (int i = 0; i < shapes.length; i++) shapes[i] = this.elements[i].shape;
        rootAnchor = new Anchor(root, root);
        pageAnchor = new Anchor(page, root);
        dockAnchor = dock == null ? null : new Anchor(dock, root);
    }

    static DesktopLayout capture(OplusLauncher profile, ViewGroup root, ViewGroup page,
            ViewGroup dock, int rotation, ModuleSettings settings) throws ReflectiveOperationException {
        if (root == null || page == null || !root.isAttachedToWindow() || !page.isShown()
                || !page.isLaidOut() || !root.isLaidOut()
                || page.isLayoutRequested() || root.isLayoutRequested()) return null;
        ViewGroup container = profile.container(page);
        if (container == null || !container.isShown() || !container.isLaidOut()
                || container.isLayoutRequested()) return null;
        RectF safe = windowBounds(root);
        WindowInsets insets = root.getRootWindowInsets();
        if (insets != null) {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            safe.left += bars.left;
            safe.top += bars.top;
            safe.right -= bars.right;
            safe.bottom -= bars.bottom;
        }
        ViewGroup dockContainer = null;
        RectF bounds = windowBounds(page);
        if (settings.dock && dock != null && dock.isShown() && dock.isLaidOut()
                && dock.getAlpha() >= .98f && axisAligned(dock, root)) {
            dockContainer = profile.container(dock);
            if (dockContainer != null && dockContainer.isShown() && dockContainer.isLaidOut()) {
                bounds.union(windowBounds(dock));
            } else {
                dockContainer = null;
            }
        }
        if (!bounds.intersect(safe) || !axisAligned(container, root)) return null;
        float density = page.getResources().getDisplayMetrics().density;
        float unit = density * 96f;
        ArrayList<Element> elements = new ArrayList<>();
        LinkedHashMap<ViewGroup, ClipState> clips = new LinkedHashMap<>();
        int movable = collect(profile, container, root, bounds, unit, density, settings, elements, clips);
        if (dockContainer != null && axisAligned(dockContainer, root)) {
            movable += collect(profile, dockContainer, root, bounds, unit, density, settings, elements, clips);
        }
        if (movable == 0 || elements.size() > MAX_BODIES) return null;
        return new DesktopLayout(root, page, dockContainer == null ? null : dock, rotation, bounds,
                unit, elements, clips.values().toArray(new ClipState[0]));
    }

    private static int collect(OplusLauncher profile, ViewGroup container, ViewGroup root,
            RectF bounds, float unit, float density, ModuleSettings settings,
            ArrayList<Element> elements, LinkedHashMap<ViewGroup, ClipState> clips)
            throws ReflectiveOperationException {
        int movable = 0;
        for (int i = 0; i < container.getChildCount(); i++) {
            View view = container.getChildAt(i);
            if (view.getVisibility() != View.VISIBLE || view.getAlpha() < .1f
                    || view.getWidth() <= 0 || view.getHeight() <= 0) continue;
            boolean icon = profile.isIcon(view) || profile.isFolder(view);
            boolean widget = view instanceof AppWidgetHostView;
            boolean move = (icon || (widget && settings.widgets))
                    && view.isLaidOut() && !containsSurface(view)
                    && view.getRotation() == 0f && view.getRotationX() == 0f
                    && view.getRotationY() == 0f;
            RectF full = windowBounds(view);
            RectF hitbox = icon ? iconBox(profile, view, full, density) : new RectF(full);
            if (!bounds.contains(hitbox)) {
                RectF visible = new RectF(hitbox);
                if (!visible.intersect(bounds)) continue;
                move &= nearlyInside(bounds, hitbox);
                hitbox = visible;
            }
            if (hitbox.width() < 6f * density || hitbox.height() < 6f * density) continue;
            PhysicsWorld.Body shape = new PhysicsWorld.Body(hitbox.left, hitbox.top, hitbox.right,
                    hitbox.bottom, move, unit);
            elements.add(new Element(view, container, shape, full));
            if (move) {
                movable++;
                for (ViewGroup parent = container; parent != root; parent = (ViewGroup) parent.getParent()) {
                    if (!clips.containsKey(parent)) clips.put(parent, new ClipState(parent));
                }
                if (!clips.containsKey(root)) clips.put(root, new ClipState(root));
            }
        }
        return movable;
    }

    private static boolean nearlyInside(RectF bounds, RectF hitbox) {
        return hitbox.left >= bounds.left - 1.1f && hitbox.top >= bounds.top - 1.1f
                && hitbox.right <= bounds.right + 1.1f && hitbox.bottom <= bounds.bottom + 1.1f;
    }

    private static RectF iconBox(OplusLauncher profile, View view, RectF full, float density)
            throws ReflectiveOperationException {
        Rect artwork = new Rect();
        profile.artworkBounds(view, artwork);
        RectF hitbox = artwork.isEmpty() ? new RectF(full) : mapToWindow(view, new RectF(artwork));
        TextView label = profile.label(view);
        if (label != null && label.isShown() && label.getAlpha() > .1f) {
            Layout layout = label.getLayout();
            if (layout != null && label.length() > 0) {
                float x = label.getTotalPaddingLeft() - label.getScrollX();
                float y = label.getTotalPaddingTop() - label.getScrollY();
                for (int i = 0; i < layout.getLineCount(); i++) {
                    hitbox.union(mapToWindow(label, new RectF(x + layout.getLineLeft(i),
                            y + layout.getLineTop(i), x + layout.getLineRight(i),
                            y + layout.getLineBottom(i))));
                }
            }
        }
        hitbox.inset(-2f * density, -2f * density);
        return hitbox.intersect(full) ? hitbox : full;
    }

    private static RectF windowBounds(View view) {
        return mapToWindow(view, new RectF(0, 0, view.getWidth(), view.getHeight()));
    }

    private static RectF mapToWindow(View view, RectF rect) {
        int[] location = new int[2];
        view.getLocationInWindow(location);
        Matrix transform = view.getMatrix();
        if (!transform.isIdentity()) {
            float[] origin = {0, 0};
            transform.mapPoints(origin);
            transform.mapRect(rect);
            rect.offset(-origin[0], -origin[1]);
        }
        rect.offset(location[0], location[1]);
        return rect;
    }

    private static boolean containsSurface(View view) {
        if (view instanceof SurfaceView) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsSurface(group.getChildAt(i))) return true;
            }
        }
        return false;
    }

    private static boolean axisAligned(View child, ViewGroup root) {
        for (View node = child; ; ) {
            if (node.getScaleX() != 1f || node.getScaleY() != 1f || node.getRotation() != 0f
                    || node.getRotationX() != 0f || node.getRotationY() != 0f) return false;
            if (node == root) return true;
            if (!(node.getParent() instanceof View)) return false;
            node = (View) node.getParent();
        }
    }

    void open() {
        open = true;
        for (ClipState clip : clips) clip.open();
    }

    PhysicsWorld makeWorld() {
        return new PhysicsWorld(shapes, bounds.left, bounds.top, bounds.right, bounds.bottom, unit);
    }

    int size() { return shapes.length; }
    float unit() { return unit; }

    Change change(ViewGroup current, int currentRotation) {
        if (current != page || rotation != currentRotation) return Change.WORKSPACE;
        if (!rootAnchor.matches(root, root, point)) return Change.LAYER;
        if (!pageAnchor.matches(page, root, point)) return Change.PAGE;
        if (dockAnchor != null && !dockAnchor.matches(dock, root, point)) return Change.DOCK;
        for (Element element : elements) {
            if (!element.valid()) return Change.ELEMENT;
        }
        for (ClipState clip : clips) {
            if (clip.changed()) return Change.CLIP;
        }
        return null;
    }

    void apply(float[] offsets) {
        for (int i = 0; i < elements.length; i++) {
            int index = i * PhysicsWorld.TRANSFORM_SIZE;
            elements[i].apply(offsets[index], offsets[index + 1], offsets[index + 2]);
        }
    }

    void close() {
        if (!open) return;
        open = false;
        Throwable failure = null;
        for (Element element : elements) {
            try {
                element.restore();
            } catch (Throwable e) {
                if (failure == null) failure = e;
            }
        }
        for (int i = clips.length - 1; i >= 0; i--) {
            try {
                clips[i].close();
            } catch (Throwable e) {
                if (failure == null) failure = e;
            }
        }
        if (failure != null) throw new IllegalStateException("Could not restore launcher views", failure);
    }

    private static final class Anchor {
        final int width, height, scrollX, scrollY;
        final int[] position = new int[2];

        Anchor(View view, ViewGroup root) {
            relativePosition(view, root, position);
            width = view.getWidth();
            height = view.getHeight();
            scrollX = view.getScrollX();
            scrollY = view.getScrollY();
        }

        boolean matches(View view, ViewGroup root, int[] work) {
            return view.isAttachedToWindow() && view.getWidth() == width && view.getHeight() == height
                    && view.getScrollX() == scrollX && view.getScrollY() == scrollY
                    && relativePosition(view, root, work)
                    && Math.abs(work[0] - position[0]) <= 1 && Math.abs(work[1] - position[1]) <= 1;
        }

        private static boolean relativePosition(View view, ViewGroup root, int[] result) {
            float x = 0f;
            float y = 0f;
            for (View node = view; node != root; ) {
                if (!(node.getParent() instanceof View)) return false;
                View parent = (View) node.getParent();
                x += node.getLeft() + node.getTranslationX() - parent.getScrollX();
                y += node.getTop() + node.getTranslationY() - parent.getScrollY();
                node = parent;
            }
            result[0] = Math.round(x);
            result[1] = Math.round(y);
            return true;
        }
    }

    private static final class Element {
        final View view;
        final ViewParent parent;
        final PhysicsWorld.Body shape;
        final Object tag;
        final int left, top, right, bottom;
        final float baseX, baseY, baseAngle, sx, sy, pivotDx, pivotDy;
        float ownedX, ownedY, ownedAngle;

        Element(View view, ViewParent parent, PhysicsWorld.Body shape, RectF full) {
            this.view = view;
            this.parent = parent;
            this.shape = shape;
            tag = view.getTag();
            left = view.getLeft();
            top = view.getTop();
            right = view.getRight();
            bottom = view.getBottom();
            ownedX = baseX = view.getTranslationX();
            ownedY = baseY = view.getTranslationY();
            ownedAngle = baseAngle = view.getRotation();
            sx = view.getScaleX();
            sy = view.getScaleY();
            pivotDx = shape.homeX - (full.left + sx * view.getPivotX());
            pivotDy = shape.homeY - (full.top + sy * view.getPivotY());
        }

        boolean valid() {
            return view.getParent() == parent && view.getVisibility() == View.VISIBLE
                    && view.getTag() == tag
                    && view.getLeft() == left && view.getTop() == top && view.getRight() == right
                    && view.getBottom() == bottom
                    && view.getScaleX() == sx && view.getScaleY() == sy
                    && view.getTranslationX() == ownedX && view.getTranslationY() == ownedY
                    && view.getRotation() == ownedAngle;
        }

        void apply(float dx, float dy, float angle) {
            if (shape.inverseMass == 0f) return;
            if (angle != 0f) {
                float cos = (float) Math.cos(angle);
                float sin = (float) Math.sin(angle);
                dx += (1f - cos) * pivotDx + sin * pivotDy;
                dy += (1f - cos) * pivotDy - sin * pivotDx;
            }
            float x = baseX + dx;
            float y = baseY + dy;
            float rotation = baseAngle + (float) Math.toDegrees(angle);
            if (x != ownedX) {
                view.setTranslationX(x);
                ownedX = x;
            }
            if (y != ownedY) {
                view.setTranslationY(y);
                ownedY = y;
            }
            if (rotation != ownedAngle) {
                view.setRotation(rotation);
                ownedAngle = rotation;
            }
        }

        void restore() {
            if (shape.inverseMass == 0f) return;
            if (view.getTranslationX() == ownedX) view.setTranslationX(baseX);
            if (view.getTranslationY() == ownedY) view.setTranslationY(baseY);
            if (view.getRotation() == ownedAngle) view.setRotation(baseAngle);
        }
    }

    private static final class ClipState {
        final ViewGroup view;
        final boolean children, padding;
        private boolean changedChildren, changedPadding;

        ClipState(ViewGroup view) {
            this.view = view;
            children = view.getClipChildren();
            padding = view.getClipToPadding();
        }

        void open() {
            if (children) {
                view.setClipChildren(false);
                changedChildren = true;
            }
            if (padding) {
                view.setClipToPadding(false);
                changedPadding = true;
            }
        }

        boolean changed() { return view.getClipChildren() || view.getClipToPadding(); }

        void close() {
            if (changedChildren && !view.getClipChildren()) view.setClipChildren(true);
            if (changedPadding && !view.getClipToPadding()) view.setClipToPadding(true);
        }
    }
}
