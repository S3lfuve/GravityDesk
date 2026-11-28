package local.gravitydesk;

import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

final class OplusLauncher {
    private static final String BASE = "com.android.launcher3.";
    static final int DRAG_LAYER_ID = 0x7f0a029c;
    private static final int WORKSPACE_ID = 0x7f0a0885;
    private static final int HOTSEAT_ID = 0x7f0a0397;

    final Class<? extends Activity> activityClass;
    final Class<?> quickstep, baseActivity;
    private final Class<? extends ViewGroup> workspaceClass, cellClass, dockClass,
            containerClass, dragLayerClass, folderClass;
    private final Class<? extends TextView> iconClass;
    private final Method workspace, dock, stateManager, getStableState, stateTransition, currentPage,
            nextPage, pageAt, pageTransition, scrollTransition, switching,
            getDragController, dragging, topFloating, contents, iconBounds, folderBounds, folderName;
    private final java.lang.reflect.Field normalField;
    private Object normal;

    OplusLauncher(ClassLoader loader) throws ReflectiveOperationException {
        activityClass = type(loader, LauncherProfile.ACTIVITY).asSubclass(Activity.class);
        quickstep = type(loader, BASE + "uioverrides.QuickstepLauncher");
        baseActivity = type(loader, BASE + "Launcher");
        Class<?> paged = type(loader, BASE + "PagedView");
        Class<?> baseWorkspace = type(loader, BASE + "Workspace");
        Class<?> state = type(loader, BASE + "LauncherState");
        Class<?> manager = type(loader, BASE + "statemanager.StateManager");
        Class<?> controller = type(loader, BASE + "dragndrop.DragController");
        Class<?> floating = type(loader, BASE + "AbstractFloatingView");
        Class<?> activityContext = type(loader, BASE + "views.ActivityContext");
        Class<?> baseCell = type(loader, BASE + "CellLayout");
        workspaceClass = type(loader, BASE + "OplusWorkspace").asSubclass(ViewGroup.class);
        cellClass = type(loader, BASE + "OplusCellLayout").asSubclass(ViewGroup.class);
        dockClass = type(loader, BASE + "OplusHotseat").asSubclass(ViewGroup.class);
        dragLayerClass = type(loader, BASE + "OplusDragLayer").asSubclass(ViewGroup.class);
        containerClass = type(loader, BASE + "ShortcutAndWidgetContainer").asSubclass(ViewGroup.class);
        folderClass = type(loader, BASE + "folder.FolderIcon").asSubclass(ViewGroup.class);
        iconClass = type(loader, BASE + "BubbleTextView").asSubclass(TextView.class);

        if (!quickstep.isAssignableFrom(activityClass) || !baseActivity.isAssignableFrom(quickstep)
                || !activityContext.isAssignableFrom(activityClass)
                || !paged.isAssignableFrom(workspaceClass)
                || !baseCell.isAssignableFrom(cellClass) || !baseCell.isAssignableFrom(dockClass)) {
            throw new ReflectiveOperationException("Oplus launcher hierarchy");
        }

        workspace = method(baseActivity, "getWorkspace", workspaceClass);
        dock = method(baseActivity, "getHotseat", dockClass);
        stateManager = method(activityClass, "getStateManager", manager);
        getStableState = method(manager, "isInStableState", boolean.class,
                type(loader, BASE + "statemanager.BaseState"));
        stateTransition = method(manager, "isInTransition", boolean.class);
        currentPage = method(paged, "getCurrentPage", int.class);
        nextPage = method(paged, "getNextPage", int.class);
        pageAt = method(paged, "getPageAt", View.class, int.class);
        pageTransition = method(paged, "isPageInTransition", boolean.class);
        scrollTransition = method(workspaceClass, "isPageInTransitionByScroll", boolean.class);
        switching = method(baseWorkspace, "isSwitchingState", boolean.class);
        getDragController = method(baseActivity, "getDragController", controller);
        dragging = method(controller, "isDragging", boolean.class);
        topFloating = method(floating, "getTopOpenView", floating, activityContext);
        contents = method(baseCell, "getShortcutsAndWidgets", containerClass);
        iconBounds = method(iconClass, "getWorkspaceVisualDragBounds", void.class, Rect.class);
        folderBounds = method(folderClass, "getWorkspaceVisualDragBounds", void.class, Rect.class);
        folderName = method(folderClass, "getFolderName", iconClass);
        normalField = state.getField("NORMAL");
        if (normalField.getType() != state) throw new NoSuchFieldException("LauncherState.NORMAL");
    }

    ViewGroup workspace(Activity activity) throws ReflectiveOperationException {
        return checkedView(workspaceClass, call(workspace, activity), activity, WORKSPACE_ID);
    }

    ViewGroup dock(Activity activity) throws ReflectiveOperationException {
        return checkedView(dockClass, call(dock, activity), activity, HOTSEAT_ID);
    }

    ViewGroup dragLayer(Activity activity) {
        View view = activity.findViewById(DRAG_LAYER_ID);
        return dragLayerClass.isInstance(view) ? dragLayerClass.cast(view) : null;
    }

    ViewGroup currentCell(Activity activity, ViewGroup workspace) throws ReflectiveOperationException {
        if (workspace == null || !workspace.isShown() || workspace.getWindowVisibility() != View.VISIBLE
                || workspace.getAlpha() < .98f || (boolean) call(switching, workspace)
                || (boolean) call(pageTransition, workspace)
                || (boolean) call(scrollTransition, workspace)) return null;
        Object manager = call(stateManager, activity);
        if (normal == null) normal = normalField.get(null);
        if (normal == null || manager == null || !(boolean) call(getStableState, manager, normal)
                || (boolean) call(stateTransition, manager)) return null;
        Object controller = call(getDragController, activity);
        if (controller == null || (boolean) call(dragging, controller)
                || call(topFloating, null, activity) != null) return null;
        int page = (int) call(currentPage, workspace);
        if (page < 0 || page >= workspace.getChildCount()
                || page != (int) call(nextPage, workspace)) return null;
        Object view = call(pageAt, workspace, page);
        return cellClass.isInstance(view) ? cellClass.cast(view) : null;
    }

    ViewGroup container(ViewGroup cell) throws ReflectiveOperationException {
        Object view = call(contents, cell);
        return containerClass.isInstance(view) && ((View) view).getParent() == cell
                ? containerClass.cast(view) : null;
    }

    boolean isIcon(View view) { return iconClass.isInstance(view); }
    boolean isFolder(View view) { return folderClass.isInstance(view); }

    void artworkBounds(View view, Rect out) throws ReflectiveOperationException {
        call(isFolder(view) ? folderBounds : iconBounds, view, out);
    }

    TextView label(View view) throws ReflectiveOperationException {
        return isFolder(view) ? (TextView) call(folderName, view) : iconClass.cast(view);
    }

    static Method declared(Class<?> owner, String name, Class<?> result, Class<?>... args)
            throws NoSuchMethodException {
        Method found = owner.getDeclaredMethod(name, args);
        if (found.getReturnType() != result) throw new NoSuchMethodException(found.toString());
        return found;
    }

    private static Method method(Class<?> owner, String name, Class<?> result, Class<?>... args)
            throws NoSuchMethodException {
        Method found = owner.getMethod(name, args);
        if (!result.isAssignableFrom(found.getReturnType())) {
            throw new NoSuchMethodException(found.toString());
        }
        return found;
    }

    private static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }

    private static ViewGroup checkedView(Class<? extends ViewGroup> type, Object candidate,
            Activity activity, int id) {
        return type.isInstance(candidate) && activity.findViewById(id) == candidate
                ? type.cast(candidate) : null;
    }

    private static Object call(Method method, Object receiver, Object... args)
            throws ReflectiveOperationException {
        try {
            return method.invoke(receiver, args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw e;
        }
    }
}
