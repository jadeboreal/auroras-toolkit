package dev.aurora.toolkit;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import okhttp3.Dns;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.dnsoverhttps.DnsOverHttps;

/** Network client used only by the GitHub release updater. */
final class ToolkitUpdateHttp {
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .dns(ToolkitUpdateHttp::resolve)
            .build();

    private ToolkitUpdateHttp() {}

    static Response get(String url, String accept) throws IOException {
        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", "AuroraToolkitApp")
                .header("Accept", accept)
                .build();
        return CLIENT.newCall(request).execute();
    }

    private static List<InetAddress> resolve(String host) throws UnknownHostException {
        try {
            return Dns.SYSTEM.lookup(host);
        } catch (UnknownHostException systemFailure) {
            switch (host) {
                case "api.github.com":
                case "github.com":
                case "github-releases.githubusercontent.com":
                case "objects.githubusercontent.com":
                case "release-assets.githubusercontent.com":
                    try {
                        return Fallback.RESOLVER.lookup(host);
                    } catch (UnknownHostException fallbackFailure) {
                        UnknownHostException error = new UnknownHostException(
                                "Could not resolve " + host + " using device DNS or the updater’s HTTPS fallback");
                        error.initCause(fallbackFailure);
                        error.addSuppressed(systemFailure);
                        throw error;
                    }
                default:
                    throw systemFailure;
            }
        }
    }

    private static final class Fallback {
        static final Dns RESOLVER = create();

        private static Dns create() {
            OkHttpClient resolverClient = new OkHttpClient.Builder()
                    .callTimeout(8, TimeUnit.SECONDS)
                    .followRedirects(false)
                    .build();
            try {
                // These addresses bootstrap Cloudflare only. OkHttp still verifies the HTTPS hostname.
                return new DnsOverHttps.Builder()
                        .client(resolverClient)
                        .url(HttpUrl.get("https://cloudflare-dns.com/dns-query"))
                        .bootstrapDnsHosts(
                                InetAddress.getByName("1.1.1.1"),
                                InetAddress.getByName("1.0.0.1"),
                                InetAddress.getByName("2606:4700:4700::1111"))
                        .build();
            } catch (UnknownHostException invalidAddress) {
                throw new AssertionError(invalidAddress);
            }
        }
    }
}
