package dev.aurora.toolkit.remote;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.os.UserHandle;
import android.util.Base64;
import java.io.ByteArrayOutputStream;

/** Runs under the authorized ADB shell on the phone whose resources are being rendered. */
public final class PackageIcons {
    private PackageIcons() {}

    public static void main(String[] args) throws ReflectiveOperationException {
        int userId = Integer.parseInt(args[0]);
        int size = Integer.parseInt(args[1]);
        if (userId < 0 || size < 24 || size > 144) {
            throw new IllegalArgumentException("Invalid user or icon size");
        }
        Looper.prepareMainLooper();
        Class<?> activityThread = Class.forName("android.app.ActivityThread");
        Object thread = activityThread.getMethod("systemMain").invoke(null);
        Context systemContext = (Context) activityThread.getMethod("getSystemContext").invoke(thread);
        UserHandle user = (UserHandle) UserHandle.class.getMethod("of", int.class).invoke(null, userId);
        Context context = (Context) Context.class.getMethod("createContextAsUser", UserHandle.class, int.class)
                .invoke(systemContext, user, 0);
        PackageManager packages = context.getPackageManager();
        for (int index = 2; index < args.length; index++) {
            String name = args[index];
            try {
                ApplicationInfo app = packages.getApplicationInfo(name, PackageManager.MATCH_UNINSTALLED_PACKAGES);
                Drawable icon = app.loadIcon(packages);
                Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                try {
                    icon.setBounds(0, 0, size, size);
                    icon.draw(new Canvas(bitmap));
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    if (bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                        System.out.println("icon:" + name + ":" + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP));
                    }
                } finally {
                    bitmap.recycle();
                }
            } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
                // A package can disappear while the host is scrolling or refreshing the inventory.
            }
        }
    }
}
