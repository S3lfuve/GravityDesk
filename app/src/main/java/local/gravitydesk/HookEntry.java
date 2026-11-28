package local.gravitydesk;

import android.app.Activity;
import android.content.res.Configuration;
import android.util.Log;
import android.view.MotionEvent;

import java.lang.reflect.Method;
import java.util.ArrayList;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class HookEntry implements IXposedHookLoadPackage {
    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam param) {
        if (!LauncherProfile.PACKAGE.equals(param.packageName)
                || !LauncherProfile.PACKAGE.equals(param.processName) || !param.isFirstApplication) return;
        Registration registration = null;
        try {
            if (!LauncherProfile.matchesProcess(param.appInfo)) {
                log("Unsupported Oplus Launcher build", null);
                return;
            }
            registration = new Registration(new OplusLauncher(param.classLoader));
            registration.install();
            log("Launcher lifecycle hooks registered, waiting for the APK check", null);
        } catch (Throwable e) {
            if (registration != null) registration.disable(e, true);
            else log("Launcher ABI check rejected the hooks", e);
        }
    }

    static void log(String message, Throwable cause) {
        if (cause == null) Log.i(SettingsLink.TAG, message);
        else Log.e(SettingsLink.TAG, message, cause);
        try {
            XposedBridge.log("GravityDesk: " + message + (cause == null ? "" : " · " + cause));
        } catch (Throwable ignored) {}
    }

    private static final class Registration {
        private final OplusLauncher launcher;
        private final ArrayList<XC_MethodHook.Unhook> hooks = new ArrayList<>();
        private Activity owner;
        private DesktopSession session;
        private volatile boolean disabled;

        Registration(OplusLauncher launcher) { this.launcher = launcher; }

        void install() throws NoSuchMethodException {
            Class<?> activity = launcher.activityClass;
            Method resume = OplusLauncher.declared(activity, "onResume", void.class);
            Method pause = OplusLauncher.declared(activity, "onPause", void.class);
            Method stop = OplusLauncher.declared(activity, "onStop", void.class);
            Method destroy = OplusLauncher.declared(activity, "onDestroy", void.class);
            Method focus = OplusLauncher.declared(activity, "onWindowFocusChanged", void.class, boolean.class);
            Method touch = OplusLauncher.declared(activity, "dispatchTouchEvent", boolean.class, MotionEvent.class);
            Method configuration = OplusLauncher.declared(launcher.quickstep, "onConfigurationChanged",
                    void.class, Configuration.class);

            hook(resume, null, param -> {
                Activity nextOwner = (Activity) param.thisObject;
                if (owner != nextOwner) {
                    dispose(0);
                    session = new DesktopSession(nextOwner, launcher, this::disable);
                    owner = nextOwner;
                }
                session.resume();
            });
            hook(pause, param -> {
                if (owner == param.thisObject) session.pause();
            }, null);
            hook(stop, null, param -> {
                if (owner == param.thisObject) session.stop();
            });
            hook(destroy, param -> {
                if (owner == param.thisObject) dispose(0);
            }, null);
            hook(focus, param -> {
                if (owner == param.thisObject && !(boolean) param.args[0]) session.focus(false);
            }, param -> {
                if (owner == param.thisObject && (boolean) param.args[0]) session.focus(true);
            });
            hook(configuration, param -> {
                if (owner == param.thisObject) session.changingConfiguration();
            }, null);
            hook(touch, param -> {
                if (owner == param.thisObject && session.touch((MotionEvent) param.args[0])) {
                    param.setResult(true);
                }
            }, null);
        }

        void disable(Throwable cause, boolean unsupported) {
            if (disabled) return;
            disabled = true;
            log(unsupported ? "Launcher compatibility check failed" : "Critical error, hooks disabled", cause);
            try {
                dispose(unsupported ? ModuleSettings.UNSUPPORTED : ModuleSettings.ERROR);
            } catch (Throwable e) {
                log("Error while ending the session", e);
            }
            for (XC_MethodHook.Unhook hook : hooks) {
                try {
                    hook.unhook();
                } catch (Throwable e) {
                    log("Could not remove a disabled hook", e);
                }
            }
            hooks.clear();
        }

        private void dispose(int finalState) {
            DesktopSession previous = session;
            owner = null;
            session = null;
            if (previous != null) previous.close(finalState);
        }

        private void hook(Method method, Hook before, Hook after) {
            XC_MethodHook.Unhook handle = XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (before != null) run(before, param);
                }
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (after != null && !param.hasThrowable()) run(after, param);
                }
            });
            if (handle == null) throw new IllegalStateException("Hook rejected: " + method.getName());
            hooks.add(handle);
        }

        private void run(Hook callback, XC_MethodHook.MethodHookParam param) {
            if (disabled || param.thisObject.getClass() != launcher.activityClass) return;
            try {
                callback.run(param);
            } catch (Throwable e) {
                disable(e, false);
            }
        }
    }

    private interface Hook {
        void run(XC_MethodHook.MethodHookParam param) throws ReflectiveOperationException;
    }
}
