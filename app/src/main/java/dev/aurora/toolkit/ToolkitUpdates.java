package dev.aurora.toolkit;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class ToolkitUpdates {
    private static final String RELEASES_API = "https://api.github.com/repositories/1429091004/releases";
    private static final Pattern VERSION = Pattern.compile(
            "(?i)^(?:release[._-])?([vb])?(\\d+)(?:\\.(\\d+)(?:\\.(\\d+))?)?(?:[-.]?(beta|b)[.-]?(\\d+))?$");

    private ToolkitUpdates() {}

    public static final class Result {
        public final String note;
        public final String downloadUrl;

        Result(String note, String downloadUrl) {
            this.note = note;
            this.downloadUrl = downloadUrl;
        }
    }

    public static Result check(boolean beta, String currentVersion) {
        try {
            return latestUpdate(readReleases(), beta, currentVersion);
        } catch (IOException | JSONException | IllegalArgumentException error) {
            return new Result("Update check failed: " + error.getMessage(), null);
        }
    }

    private static JSONArray readReleases() throws IOException, JSONException {
        HttpURLConnection connection = openConnection(new URL(RELEASES_API + "?per_page=50"));
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) throw new IOException("GitHub returned HTTP " + status);
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int size;
                while ((size = input.read(buffer)) != -1) {
                    if (output.size() + size > 4 * 1024 * 1024) throw new IOException("Release list is too large");
                    output.write(buffer, 0, size);
                }
                return new JSONArray(new String(output.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }

    static HttpURLConnection openConnection(URL url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestProperty("User-Agent", "AuroraToolkitApp");
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(15_000);
        return connection;
    }

    static Result latestUpdate(JSONArray releases, boolean beta, String currentVersion) {
        Version installed = Version.parse(currentVersion);
        if (installed == null) throw new IllegalArgumentException("Invalid installed version");
        Version best = null;
        String bestUrl = null;
        for (int i = 0; i < releases.length(); i++) {
            JSONObject release = releases.optJSONObject(i);
            if (release == null || release.optBoolean("draft")) continue;
            boolean prerelease = release.optBoolean("prerelease");
            if (prerelease && !beta) continue;
            Version releaseVersion = Version.parse(release.optString("name"));
            if (releaseVersion == null) releaseVersion = Version.parse(release.optString("tag_name"));
            JSONArray assets = release.optJSONArray("assets");
            if (assets == null) continue;
            for (int j = 0; j < assets.length(); j++) {
                JSONObject asset = assets.optJSONObject(j);
                if (asset == null) continue;
                String name = asset.optString("name");
                String url = asset.optString("browser_download_url");
                if (!name.toLowerCase(java.util.Locale.ROOT).endsWith(".atk") || !isReleaseApk(url)) continue;
                Version version = Version.parse(name.substring(0, name.length() - 4));
                if (version == null) version = releaseVersion;
                if (version == null || (version.beta || prerelease) != beta) continue;
                if (prerelease && !version.beta) {
                    version = new Version(version.major, version.minor, version.patch, true, 0);
                }
                if (best == null || version.compareTo(best) > 0) {
                    best = version;
                    bestUrl = url;
                }
            }
        }
        String channel = beta ? "beta" : "stable";
        if (best == null) return new Result("No .atk file found on the " + channel + " channel.", null);
        int comparison = best.compareTo(installed);
        if (comparison == 0) return new Result("You already have the latest " + channel + " version (" + best + ").", null);
        if (comparison < 0) return new Result("GitHub’s latest " + channel + " version (" + best + ") is older than this build.", null);
        return new Result("Found " + best + ". Preparing the update…", bestUrl);
    }

    static boolean isReleaseApk(String url) {
        try {
            URI uri = URI.create(url);
            String path = uri.getPath();
            return "https".equalsIgnoreCase(uri.getScheme()) && "github.com".equalsIgnoreCase(uri.getHost())
                    && uri.getPort() == -1 && uri.getUserInfo() == null && uri.getRawQuery() == null
                    && uri.getRawFragment() == null && path != null
                    && path.toLowerCase(java.util.Locale.ROOT).matches("/[^/]+/[^/]+/releases/download/[^/]+/[^/]+\\.atk");
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

    private static final class Version implements Comparable<Version> {
        final int major;
        final int minor;
        final int patch;
        final boolean beta;
        final int betaNumber;

        Version(int major, int minor, int patch, boolean beta, int betaNumber) {
            this.major = major;
            this.minor = minor;
            this.patch = patch;
            this.beta = beta;
            this.betaNumber = betaNumber;
        }

        static Version parse(String text) {
            Matcher match = VERSION.matcher(text.trim());
            if (!match.matches()) return null;
            try {
                boolean beta = "b".equalsIgnoreCase(match.group(1)) || match.group(5) != null;
                return new Version(number(match.group(2)), number(match.group(3)), number(match.group(4)),
                        beta, number(match.group(6)));
            } catch (NumberFormatException error) {
                return null;
            }
        }

        private static int number(String value) {
            return value == null ? 0 : Integer.parseInt(value);
        }

        @Override
        public int compareTo(Version other) {
            int order = Integer.compare(major, other.major);
            if (order == 0) order = Integer.compare(minor, other.minor);
            if (order == 0) order = Integer.compare(patch, other.patch);
            if (order == 0) order = Boolean.compare(other.beta, beta);
            if (order == 0) order = Integer.compare(betaNumber, other.betaNumber);
            return order;
        }

        @Override
        public String toString() {
            String text = minor == 0 && patch == 0 ? Integer.toString(major)
                    : major + "." + minor + (patch == 0 ? "" : "." + patch);
            return beta ? "v" + text + "-beta." + betaNumber : "v" + text;
        }
    }
}
