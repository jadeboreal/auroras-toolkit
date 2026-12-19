package dev.aurora.toolkit;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class ToolkitUpdates {
    public static final String UPDATER_VERSION = "v1.6";
    private static final String RELEASES_API = "https://api.github.com/repositories/1429091004/releases";
    private static final Pattern VERSION = Pattern.compile(
            "(?i)^(?:release[._-])?([vb])?(\\d+)(?:\\.(\\d+)(?:\\.(\\d+))?)?(?:[-.]?(beta|b)[.-]?(\\d+))?$");

    private ToolkitUpdates() {}

    public static final class Result {
        public final String note;
        public final String downloadUrl;
        public final Release release;

        Result(String note, String downloadUrl) {
            this(note, downloadUrl, null);
        }

        Result(String note, String downloadUrl, Release release) {
            this.note = note;
            this.downloadUrl = downloadUrl;
            this.release = release;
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
        JSONArray releases = new JSONArray();
        boolean hasNext;
        int page = 1;
        do {
            HttpURLConnection connection = openConnection(new URL(RELEASES_API + "?per_page=100&page=" + page));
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
                    JSONArray batch = new JSONArray(new String(output.toByteArray(), StandardCharsets.UTF_8));
                    for (int i = 0; i < batch.length(); i++) releases.put(batch.get(i));
                }
                String links = connection.getHeaderField("Link");
                hasNext = links != null && links.contains("rel=\"next\"");
            } finally {
                connection.disconnect();
            }
            page++;
        } while (hasNext);
        return releases;
    }

    static HttpURLConnection openConnection(URL url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestProperty("User-Agent", "AuroraToolkitApp");
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(15_000);
        return connection;
    }

    public static final class Release {
        private final Version version;
        public final String versionName;
        public final String downloadUrl;
        public final String notes;

        private Release(Version version, String downloadUrl, String notes) {
            this.version = version;
            this.versionName = version.toString();
            this.downloadUrl = downloadUrl;
            this.notes = notes;
        }
    }

    public static List<Release> downgrades(String currentVersion) throws IOException {
        try {
            return olderV2Releases(readReleases(), currentVersion);
        } catch (JSONException error) {
            throw new IOException("Could not read GitHub’s release list", error);
        }
    }

    static List<Release> olderV2Releases(JSONArray releases, String currentVersion) {
        Version installed = installedVersion(currentVersion);
        List<Release> older = new ArrayList<>();
        for (Release release : updateFiles(releases)) {
            if (release.version.major == 2 && release.version.compareTo(installed) < 0) older.add(release);
        }
        return older;
    }

    static Result latestUpdate(JSONArray releases, boolean beta, String currentVersion) {
        Version installed = installedVersion(currentVersion);
        String channel = beta ? "beta" : "stable";
        for (Release release : updateFiles(releases)) {
            Version version = release.version;
            if (version.beta != beta) continue;
            int comparison = version.compareTo(installed);
            if (comparison == 0) return new Result("You already have the latest " + channel + " version (" + version + ").", null, release);
            if (comparison < 0) return new Result("GitHub’s latest " + channel + " version (" + version + ") is older than this build.", null, release);
            return new Result("Found " + version + ". Preparing the update…", release.downloadUrl, release);
        }
        return new Result("No .atk file found on the " + channel + " channel.", null);
    }

    private static Version installedVersion(String currentVersion) {
        Version installed = Version.parse(currentVersion);
        if (installed == null) throw new IllegalArgumentException("Invalid installed version");
        return installed;
    }

    private static List<Release> updateFiles(JSONArray releases) {
        TreeMap<Version, Release> files = new TreeMap<>(Collections.reverseOrder());
        for (int i = 0; i < releases.length(); i++) {
            JSONObject release = releases.optJSONObject(i);
            if (release == null || release.optBoolean("draft")) continue;
            boolean prerelease = release.optBoolean("prerelease");
            Version releaseVersion = Version.parse(release.optString("name"));
            if (releaseVersion == null) releaseVersion = Version.parse(release.optString("tag_name"));
            String notes = release.optString("body", "").trim();
            if (notes.length() > 16_384) notes = notes.substring(0, 16_384);
            JSONArray assets = release.optJSONArray("assets");
            if (assets == null) continue;
            for (int j = 0; j < assets.length(); j++) {
                JSONObject asset = assets.optJSONObject(j);
                if (asset == null || !"uploaded".equals(asset.optString("state", "uploaded"))) continue;
                String name = asset.optString("name");
                String url = asset.optString("browser_download_url");
                if (!name.toLowerCase(Locale.ROOT).endsWith(".atk") || !isReleaseApk(url)) continue;
                Version version = Version.parse(name.substring(0, name.length() - 4));
                if (version == null) version = releaseVersion;
                if (version == null) continue;
                if (prerelease && !version.beta) {
                    version = new Version(version.major, version.minor, version.patch, true, 0);
                }
                files.putIfAbsent(version, new Release(version, url, notes));
            }
        }
        return new ArrayList<>(files.values());
    }

    static boolean isReleaseApk(String url) {
        try {
            URI uri = URI.create(url);
            String path = uri.getPath();
            return "https".equalsIgnoreCase(uri.getScheme()) && "github.com".equalsIgnoreCase(uri.getHost())
                    && uri.getPort() == -1 && uri.getUserInfo() == null && uri.getRawQuery() == null
                    && uri.getRawFragment() == null && path != null
                    && path.toLowerCase(Locale.ROOT).matches("/[^/]+/[^/]+/releases/download/[^/]+/[^/]+\\.atk");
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
