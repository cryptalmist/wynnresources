package com.crypt.wynnresources;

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
                if (Files.isRegularFile(target) && Sha1.matches(target, expectedHash)) return;

                Path temp = target.resolveSibling(expectedHash + ".part");
                Files.createDirectories(temp.getParent());

                AutoApply.log("[wynnresources] Downloading pack {} from {}", expectedHash, url);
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
                AutoApply.log("[wynnresources] Pack cached at {}", target);
                PackCache.prune(AutoApply.state().hash);
            } catch (Exception e) {
                AutoApply.warn("[wynnresources] Pack download failed: {}", e.toString());
            } finally {
                IN_PROGRESS.remove(expectedHash);
            }
        });
    }

    public static void downloadAndHash(String url) {
        if (url == null || url.isBlank()) return;
        String key = "update:" + url;
        if (!IN_PROGRESS.add(key)) return;

        EXECUTOR.submit(() -> {
            try {
                Path temp = AutoApplyPaths.cacheDir().resolve("update.part");
                Files.createDirectories(temp.getParent());

                if (!fetch(url, temp)) {
                    Files.deleteIfExists(temp);
                    return;
                }

                String hash = Sha1.of(temp);
                Path target = AutoApplyPaths.cachedPack(hash);
                if (Files.exists(target)) {
                    Files.deleteIfExists(temp);
                    AutoApply.log("[wynnresources] Update check: already have pack {}", hash);
                    return;
                }

                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                AutoApply.log(
                        "[wynnresources] Update check: downloaded new pack {} (used once the server confirms it)",
                        hash);
                PackCache.prune(AutoApply.state().hash);
            } catch (Exception e) {
                AutoApply.warn("[wynnresources] Update download failed: {}", e.toString());
            } finally {
                IN_PROGRESS.remove(key);
            }
        });
    }

    private static boolean fetch(String url, Path destination) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMinutes(5))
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
}
