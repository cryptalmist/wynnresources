package com.crypt.wynnresources;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Keeps the cache small: the pack the server currently expects plus the newest
 * download are kept, everything else is removed.
 */
public final class PackCache {
    private static final long PART_MAX_AGE_MS = 24L * 60 * 60 * 1000;

    private PackCache() {}

    public static void prune(String primaryHash) {
        Path dir = AutoApplyPaths.cacheDir();
        if (!Files.isDirectory(dir)) return;

        try (Stream<Path> stream = Files.list(dir)) {
            List<Path> files = stream.filter(Files::isRegularFile).toList();

            List<Path> packs = files.stream()
                    .filter(path -> path.getFileName().toString().endsWith(".zip"))
                    .sorted(Comparator.comparingLong(PackCache::lastModified).reversed())
                    .toList();

            Set<String> keep = new HashSet<>();
            if (primaryHash != null && !primaryHash.isEmpty()) {
                keep.add(primaryHash + ".zip");
            }
            if (!packs.isEmpty()) {
                keep.add(packs.get(0).getFileName().toString());
            }

            for (Path pack : packs) {
                String name = pack.getFileName().toString();
                if (keep.contains(name)) continue;

                try {
                    if (Files.deleteIfExists(pack)) {
                        AutoApply.info("[wynnresources] Removed old cached pack {}", name);
                    }
                } catch (IOException e) {
                    AutoApply.LOGGER.warn("[wynnresources] Could not remove cached pack {}", name, e);
                }
            }

            long now = System.currentTimeMillis();
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (name.endsWith(".part") && now - lastModified(file) > PART_MAX_AGE_MS) {
                    Files.deleteIfExists(file);
                    AutoApply.info("[wynnresources] Removed stale partial download {}", name);
                }
            }
        } catch (IOException e) {
            AutoApply.LOGGER.warn("[wynnresources] Cache cleanup failed", e);
        }
    }

    private static long lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }
}
