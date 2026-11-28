package local.gravitydesk;

import android.content.res.Configuration;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.appwidget.AppWidgetHostView;

import dalvik.system.PathClassLoader;

import java.lang.reflect.Member;

public final class RuntimeCheck {
    public static void main(String[] args) throws Exception {
        check(LauncherProfile.matchesApk(), "exact launcher APK hash");
        String path = LauncherProfile.APK;
        ClassLoader host = new PathClassLoader(path, RuntimeCheck.class.getClassLoader());
        OplusLauncher launcher = new OplusLauncher(host);
        Class<?> activity = launcher.activityClass;
        OplusLauncher.declared(activity, "onResume", void.class);
        OplusLauncher.declared(activity, "onPause", void.class);
        OplusLauncher.declared(activity, "onStop", void.class);
        OplusLauncher.declared(activity, "onDestroy", void.class);
        OplusLauncher.declared(activity, "onWindowFocusChanged", void.class, boolean.class);
        OplusLauncher.declared(launcher.quickstep, "onConfigurationChanged", void.class, Configuration.class);
        OplusLauncher.declared(activity, "dispatchTouchEvent", boolean.class, MotionEvent.class);
        check(AppWidgetHostView.class.isAssignableFrom(
                host.loadClass("com.android.launcher3.widget.CustomLauncherAppWidgetHostView")), "widget type");
        check(ViewGroup.class.isAssignableFrom(
                host.loadClass("com.android.launcher3.folder.FlexibleFolderIcon")), "folder type");

        ClassLoader module = RuntimeCheck.class.getClassLoader();
        Class<?> entry = Class.forName("local.gravitydesk.HookEntry", false, module);
        Class<?> api = Class.forName("de.robv.android.xposed.IXposedHookLoadPackage", false, module);
        Class<?> hook = Class.forName("de.robv.android.xposed.XC_MethodHook", false, module);
        Class<?> bridge = Class.forName("de.robv.android.xposed.XposedBridge", false, module);
        check(api.isAssignableFrom(entry), "legacy module entry point");
        Class<?> handle = bridge.getMethod("hookMethod", Member.class, hook).getReturnType();
        check(handle.getMethod("unhook").getReturnType() == void.class, "hook handle API");
        System.out.println("PASS: Oplus Launcher 17.3.12 and LSPosed 7912 ABI resolved on Android ART");
    }

    private static void check(boolean test, String description) {
        if (!test) throw new AssertionError(description);
    }
}
