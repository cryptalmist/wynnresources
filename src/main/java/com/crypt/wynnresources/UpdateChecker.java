package com.crypt.wynnresources;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public final class UpdateChecker {
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private UpdateChecker() {}

    public static void checkAsync(String url, PackState state) {
        PackDownloader.executor().submit(() -> {
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                        .method("HEAD", HttpRequest.BodyPublishers.noBody())
                        .timeout(Duration.ofSeconds(20))
                        .build();
                HttpResponse<Void> response = CLIENT.send(request, HttpResponse.BodyHandlers.discarding());

                int code = response.statusCode();
                if (code >= 400) {
                    AutoApply.LOGGER.warn(
                            "[wynnresources] Update check got HTTP {}; the URL may have expired and will be recaptured on the next join",
                            code);
                    return;
                }

                String etag = response.headers().firstValue("ETag").orElse("");
                long length = response.headers().firstValueAsLong("Content-Length").orElse(-1);

                boolean changed = (!etag.isEmpty() && !etag.equals(state.etag))
                        || (length > 0 && state.contentLength > 0 && length != state.contentLength);

                state.etag = etag;
                state.contentLength = length;
                state.lastChecked = System.currentTimeMillis();
                state.save();

                if (changed) {
                    AutoApply.LOGGER.info(
                            "[wynnresources] Pack changed on the server (etag={}, length={}), downloading", etag, length);
                    PackDownloader.downloadAndHash(url);
                } else {
                    AutoApply.LOGGER.info("[wynnresources] Pack is up to date (etag={}, length={})", etag, length);
                }
            } catch (Exception e) {
                AutoApply.LOGGER.warn("[wynnresources] Update check failed: {}", e.toString());
            }
        });
    }
}
