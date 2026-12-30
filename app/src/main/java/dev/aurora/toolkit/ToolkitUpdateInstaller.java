package dev.aurora.toolkit;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.Arrays;
import java.util.HashSet;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class ToolkitUpdateInstaller {
    private static final long MAX_BYTES = 256L * 1024 * 1024;
    private ToolkitUpdateInstaller() {}

    public static final class DowngradeRequired extends IOException {
        public final String installed;
        public final String incoming;

        DowngradeRequired(PackageInfo installed, PackageInfo incoming) {
            super("Confirm the older build before opening the installer");
            this.installed = installed.versionName;
            this.incoming = incoming.versionName;
        }
    }

    public static void discard(Context context) {
        pending(context).delete();
    }

    public static String open(Context context, String url) throws IOException {
        return openRelease(context, url, false);
    }

    public static String openDowngrade(Context context, String url) throws IOException {
        return openRelease(context, url, true);
    }

    private static String openRelease(Context context, String url, boolean requireOlder) throws IOException {
        if (!ToolkitUpdates.isReleaseApk(url)) throw new IOException("Invalid GitHub update link");
        try (Response response = ToolkitUpdateHttp.get(url, "application/octet-stream")) {
            int status = response.code();
            if (status != HttpURLConnection.HTTP_OK) throw new IOException("GitHub returned HTTP " + status);
            ResponseBody body = response.body();
            if (body == null) throw new IOException("GitHub returned an empty download");
            try (InputStream input = body.byteStream()) {
                stage(context, input, body.contentLength(), requireOlder);
            }
        }
        return openPending(context);
    }

    public static String openFile(Context context, Uri uri) throws IOException {
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("The file could not be opened");
            stage(context, input, -1, false);
        }
        return openPending(context);
    }

    public static boolean hasPending(Context context, boolean allowOlder) {
        File file = pending(context);
        if (!file.isFile()) return false;
        try {
            long incoming = version(verifyPackage(context, file));
            long current = version(installed(context));
            if (incoming > current || (allowOlder && incoming < current)) return true;
        } catch (IOException ignored) {
            // An invalid cached package cannot be resumed.
        }
        discard(context);
        return false;
    }

    public static String openPending(Context context) throws IOException {
        File apk = pending(context);
        PackageInfo incoming = verifyPackage(context, apk);
        PackageInfo installed = installed(context);
        if (version(incoming) == version(installed)) {
            discard(context);
            return "This build is already installed (" + installed.versionName + ").";
        }
        if (version(incoming) < version(installed)) {
            throw new DowngradeRequired(installed, incoming);
        }
        if (!context.getPackageManager().canRequestPackageInstalls()) {
            Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.fromParts("package", context.getPackageName(), null));
            context.startActivity(settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Allow Toolkit to install unknown apps, then tap Continue Update.";
        }
        Uri uri = FileProvider.getUriForFile(context, context.getPackageName() + ".files", apk);
        Intent install = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(install);
        return "Opened Android’s installer. Confirm the update there.";
    }

    private static File pending(Context context) {
        return new File(new File(context.getCacheDir(), "installer"), "aurora-toolkit-update.apk");
    }

    static File verifiedDowngrade(Context context) throws IOException {
        File apk = pending(context);
        if (version(verifyPackage(context, apk)) >= version(installed(context))) {
            throw new IOException("The selected release is not an older build");
        }
        return apk;
    }

    private static void stage(Context context, InputStream input, long expected, boolean requireOlder) throws IOException {
        if (expected > MAX_BYTES) throw new IOException("The update is too large");
        File apk = pending(context);
        File directory = apk.getParentFile();
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot create the installer cache");
        File staging = File.createTempFile("aurora-update-", ".apk", directory);
        try {
            try (FileOutputStream output = new FileOutputStream(staging)) {
                byte[] buffer = new byte[32 * 1024];
                long total = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_BYTES) throw new IOException("The update is too large");
                    output.write(buffer, 0, count);
                }
                if (expected >= 0 && total != expected) throw new IOException("Download was incomplete");
            }
            PackageInfo incoming = verifyPackage(context, staging);
            if (requireOlder && version(incoming) >= version(installed(context))) {
                throw new IOException("The selected release is not an older build");
            }
            if (!staging.renameTo(apk)) throw new IOException("Cannot save the verified update");
        } finally {
            staging.delete();
        }
    }

    @SuppressWarnings("deprecation")
    private static PackageInfo verifyPackage(Context context, File apk) throws IOException {
        PackageManager packages = context.getPackageManager();
        String name = context.getPackageName();
        PackageInfo incoming = packages.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
        if (incoming == null || !name.equals(incoming.packageName)) {
            throw new IOException("Choose a Toolkit .atk or APK update");
        }
        PackageInfo installed = installed(context);
        if (incoming.signatures == null || installed.signatures == null || incoming.signatures.length == 0
                || !new HashSet<>(Arrays.asList(installed.signatures))
                       .equals(new HashSet<>(Arrays.asList(incoming.signatures)))) {
            throw new IOException("The update uses a different signing key");
        }
        return incoming;
    }

    @SuppressWarnings("deprecation")
    private static PackageInfo installed(Context context) throws IOException {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES);
        } catch (PackageManager.NameNotFoundException error) {
            throw new IOException("Cannot read Toolkit’s installed package", error);
        }
    }

    @SuppressWarnings("deprecation")
    private static long version(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }
}
