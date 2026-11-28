package local.gravitydesk;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

final class LauncherProfile {
    static final String PACKAGE = "com.android.launcher";
    static final String ACTIVITY = "com.android.launcher.Launcher";
    static final String APK = "/system_ext/priv-app/OplusLauncher/OplusLauncher.apk";
    static final long VERSION = 170030012L;
    private static final long APK_SIZE = 70_562_563L;
    private static final String APK_SHA256 = "af89139f18857f5c9e130cd492f08dc1a3e26b131aec74490432b2c590ac972e";

    static boolean matchesProcess(ApplicationInfo info) {
        return Build.VERSION.SDK_INT == 37 && info != null && APK.equals(info.sourceDir)
                && (info.splitSourceDirs == null || info.splitSourceDirs.length == 0)
                && (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                && new File(APK).length() == APK_SIZE;
    }

    static boolean matchesInstalled(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(PACKAGE, 0);
            return matchesProcess(info.applicationInfo) && info.getLongVersionCode() == VERSION
                    && "17.3.12".equals(info.versionName);
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static boolean matchesApk() throws IOException, NoSuchAlgorithmException {
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        try (FileInputStream apk = new FileInputStream(APK)) {
            byte[] buffer = new byte[48 * 1024];
            int bytes;
            while ((bytes = apk.read(buffer)) != -1) hash.update(buffer, 0, bytes);
        }
        StringBuilder hex = new StringBuilder(64);
        for (byte b : hash.digest()) {
            hex.append(Character.forDigit((b & 0xff) >>> 4, 16));
            hex.append(Character.forDigit(b & 15, 16));
        }
        return APK_SHA256.equals(hex.toString());
    }
}
