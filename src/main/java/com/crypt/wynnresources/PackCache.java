package com.crypt.wynnresources;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Keeps the download cache small without ever deleting a pack that is in use.
 *
 * <p>The current pack, every selected pack and any requested number of newer
 * versions are kept. Deleting a pack file does not remove it from Minecraft's
 * pack repository, so callers must reload the repository when this reports a
 * removal.
 */
public final class PackCache {
    private static final long PART_MAX_AGE_MS = 24L * 60 * 60 * 1000;

    private PackCache() {}

    /**
     * Removes cached packs that are not the current pack, not selected and not
     * one of the newest {@code keepOld} other versions.
     *
     * @return true when at least one pack file was removed
     */
    public static boolean prune(String currentHash, int keepOld, Set<String> selectedHashes) {
        Path dir = AutoApplyPaths.cacheDir();
        if (!Files.isDirectory(dir)) return false;

        boolean removed = deletePacks(dir, currentHash, Math.max(0, keepOld), selectedHashes);
        removed = removeStaleParts(dir) || removed;
        return removed;
    }

    /** Removes abandoned partial downloads without touching any pack. */
    public static void cleanupPartials() {
        Path dir = AutoApplyPaths.cacheDir();
        if (!Files.isDirectory(dir)) return;
        removeStaleParts(dir);
    }

    private static boolean deletePacks(
            Path dir, String currentHash, int keepOld, Set<String> selectedHashes) {
        List<Path> packs = new ArrayList<>();
        try (Stream<Path> stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".zip"))
                    .sorted(Comparator.comparingLong(PackCache::lastModified).reversed())
                    .forEach(packs::add);
        } catch (IOException e) {
            AutoApply.warnQuiet("[wynnresources] Cache cleanup failed", e);
            return false;
        }

        Set<String> keep = new HashSet<>();
        if (currentHash != null && !currentHash.isEmpty()) {
            keep.add(currentHash + ".zip");
        }
        if (selectedHashes != null) {
            for (String hash : selectedHashes) {
                if (hash != null && !hash.isEmpty()) {
                    keep.add(hash + ".zip");
                }
            }
        }

        int extraKept = 0;
        boolean removed = false;
        for (Path pack : packs) {
            String name = pack.getFileName().toString();
            if (keep.contains(name)) continue;

            if (extraKept < keepOld) {
                extraKept++;
                keep.add(name);
                continue;
            }

            try {
                if (Files.deleteIfExists(pack)) {
                    removed = true;
                    AutoApply.info("[wynnresources] Removed old cached pack {}", name);
                }
            } catch (IOException e) {
                // Windows keeps selected packs open; the next reload (or the next
                // start) gets rid of these instead.
                AutoApply.warnQuiet(
                        "[wynnresources] Could not remove cached pack {} yet: {}",
                        name,
                        e.toString());
            }
        }
        return removed;
    }

    private static boolean removeStaleParts(Path dir) {
        boolean removed = false;
        long now = System.currentTimeMillis();

        try (Stream<Path> stream = Files.list(dir)) {
            for (Path file : stream.filter(Files::isRegularFile).toList()) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".part")) continue;
                if (now - lastModified(file) <= PART_MAX_AGE_MS) continue;

                try {
                    if (Files.deleteIfExists(file)) {
                        removed = true;
                        AutoApply.info("[wynnresources] Removed stale partial download {}", name);
                    }
                } catch (IOException e) {
                    AutoApply.warnQuiet(
                            "[wynnresources] Could not remove partial download {} yet: {}",
                            name,
                            e.toString());
                }
            }
        } catch (IOException e) {
            AutoApply.warnQuiet("[wynnresources] Cache cleanup failed", e);
        }
        return removed;
    }

    private static long lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }
}
