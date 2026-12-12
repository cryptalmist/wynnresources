package com.crypt.wynnresources;

import net.fabricmc.loader.api.FabricLoader;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PackDownloader {
    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "wynnresources-downloader");
        thread.setDaemon(true);
        return thread;
    });
    private static final Set<String> IN_PROGRESS = ConcurrentHashMap.newKeySet();
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private PackDownloader() {}

    public static ExecutorService executor() {
        return EXECUTOR;
    }

    public static void download(String url, String expectedHash) {
        if (url == null || url.isBlank() || expectedHash == null || expectedHash.isBlank()) return;
        if (!IN_PROGRESS.add(expectedHash)) return;

        EXECUTOR.submit(() -> {
            try {
                Path target = AutoApplyPaths.cachedPack(expectedHash);
                if (Files.isRegularFile(target) && Sha1.matches(target, expectedHash)) {
                    AutoApply.service().onPackReady(expectedHash);
                    return;
                }

                Path temp = target.resolveSibling(expectedHash + ".part");
                Files.createDirectories(temp.getParent());

                AutoApply.info("[wynnresources] Downloading pack {} from {}", expectedHash, url);
                if (!fetch(url, temp)) {
                    Files.deleteIfExists(temp);
                    return;
                }

                String actual = Sha1.of(temp);
                if (!actual.equalsIgnoreCase(expectedHash)) {
                    AutoApply.warn(
                            "[wynnresources] SHA-1 mismatch (expected {}, got {}), discarding download",
                            expectedHash,
                            actual);
                    Files.deleteIfExists(temp);
                    return;
                }

                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                AutoApply.info("[wynnresources] Pack cached at {}", target);
                AutoApply.service().onPackReady(expectedHash);
            } catch (Exception e) {
                AutoApply.warn("[wynnresources] Pack download failed: {}", e.toString());
            } finally {
                IN_PROGRESS.remove(expectedHash);
            }
        });
    }

    private static boolean fetch(String url, Path destination) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMinutes(5))
                .header("User-Agent", userAgent())
                .header("Accept", "*/*")
                .GET()
                .build();
        HttpResponse<InputStream> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofInputStream());

        if (response.statusCode() != 200) {
            AutoApply.warn("[wynnresources] HTTP {} while downloading {}", response.statusCode(), url);
            return false;
        }

        long total = response.headers().firstValueAsLong("Content-Length").orElse(-1);
        try (InputStream in = response.body(); OutputStream out = Files.newOutputStream(destination)) {
            byte[] buffer = new byte[64 * 1024];
            long read = 0;
            long lastLog = System.currentTimeMillis();
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
                read += count;

                long now = System.currentTimeMillis();
                if (now - lastLog >= 1000) {
                    logProgress(read, total);
                    lastLog = now;
                }
            }
            logProgress(read, total);
        }
        return true;
    }

    private static void logProgress(long read, long total) {
        if (!AutoApply.config().logProgress) return;

        if (total > 0) {
            AutoApply.progress("[wynnresources] Downloading... {}% ({}/{})", read * 100 / total, read, total);
        } else {
            AutoApply.progress("[wynnresources] Downloading... {} bytes", read);
        }
    }

    /**
     * Wynncraft's CDN rejects requests without a Minecraft user-agent, and so does
     * vanilla's own pack downloader, so mirror the header it sends.
     */
    private static String userAgent() {
        String version = FabricLoader.getInstance()
                .getModContainer("minecraft")
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("1.21.11");
        return "Minecraft Java/" + version;
    }
}
