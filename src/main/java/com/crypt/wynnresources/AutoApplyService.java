package com.crypt.wynnresources;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public final class AutoApplyService {
    private final AutoApplyConfig config;
    private final PackState state;
    /** Set by /wynnresources apply so a manual apply survives the first download. */
    private boolean manualApplyPending;

    public AutoApplyService(AutoApplyConfig config, PackState state) {
        this.config = config;
        this.state = state;
    }

    /**
     * Called when the server pushes its resource pack.
     *
     * @return true when the push must be cancelled, which is always the case for
     *     a target server: the server is simply told the pack is already loaded,
     *     while the actual pack file is downloaded and managed by this mod.
     */
    public boolean onResourcePackPush(UUID id, String url, String hash, boolean required) {
        Minecraft mc = Minecraft.getInstance();
        if (!config.enabled) return false;
        if (url == null || url.isBlank() || hash == null || hash.isBlank()) return false;

        // Do not depend on mc.getCurrentServer() here: it can still be null when
        // the push arrives. The pack URL itself identifies Wynncraft reliably.
        if (!isTargetPack(url, hash)) return false;

        String previousHash = state.hash;
        boolean changed = !hash.equals(previousHash) || !url.equals(state.url);

        state.packId = id.toString();
        state.url = url;
        state.hash = hash;
        state.save();

        Path cached = AutoApplyPaths.cachedPack(hash);
        boolean cachedValid = Files.isRegularFile(cached);

        if (changed) {
            AutoApply.info(
                    "[wynnresources] Captured pack hash={} url={} required={}", hash, url, required);
            AutoApply.chat(
                    "Wynncraft pack " + shortHash(hash) + " detected",
                    ChatFormatting.GRAY,
                    "Hash: " + hash,
                    "URL: " + url,
                    "Required: " + required,
                    "Server push skipped; the mod manages this pack.");
        }

        if (!cachedValid) {
            AutoApply.info("[wynnresources] Downloading pack {} from {}", hash, url);
            AutoApply.chat(
                    "Downloading Wynncraft pack " + shortHash(hash) + "...",
                    ChatFormatting.YELLOW,
                    "The server push is skipped.",
                    "URL: " + url);
            PackDownloader.download(url, hash);
            return true;
        }

        if (changed) {
            AutoApply.chat(
                    "Wynncraft pack " + shortHash(hash) + " ready",
                    ChatFormatting.GREEN,
                    "Hash: " + hash,
                    "URL: " + url,
                    "File: " + cached);
        } else {
            AutoApply.info("[wynnresources] Pack {} cached; server push skipped", shortHash(hash));
        }

        if (config.autoApply) {
            mc.execute(() -> {
                boolean applied = ensureSelected(hash);
                if (!applied) {
                    cleanCache(mc, false);
                    return;
                }
                if (mc.level == null) {
                    cleanCache(mc, false);
                    return;
                }
                mc.reloadResourcePacks()
                        .whenComplete((ignored, error) -> mc.execute(() -> cleanCache(mc, false)));
            });
        }

        // Verifies the cached file off-thread and repairs it if it is corrupt.
        // Stays quiet when everything is fine.
        PackDownloader.download(url, hash);
        return true;
    }

    /** Runs once at startup, after Minecraft loaded the saved resource pack list. */
    public void preload() {
        if (!config.enabled) return;

        Minecraft mc = Minecraft.getInstance();
        PackRepository repository = mc.getResourcePackRepository();
        List<String> selected = new ArrayList<>(repository.getSelectedIds());
        int current = indexOfPreloaded(selected);

        if (state.hash.isEmpty()) {
            if (current >= 0) {
                selected.remove(current);
                persist(mc, repository, selected);
            }
            if (state.autoSelected) {
                state.autoSelected = false;
                state.save();
            }
            return;
        }

        String id = AutoApplyPackProvider.PREFIX + state.hash;
        Path cached = AutoApplyPaths.cachedPack(state.hash);

        if (!Files.isRegularFile(cached)) {
            if (current >= 0) {
                selected.remove(current);
                persist(mc, repository, selected);
            }
            // The cache is gone, so the pack cannot have been deliberately
            // disabled by the user. Let the next download select it again.
            state.autoSelected = false;
            state.save();

            // Fill the cache at startup from the last captured URL, so the next
            // join usually does not have to wait for a download.
            if (state.url != null && !state.url.isBlank()) {
                AutoApply.info(
                        "[wynnresources] Cached pack missing; downloading {} in the background",
                        shortHash(state.hash));
                PackDownloader.download(state.url, state.hash);
            } else {
                AutoApply.info("[wynnresources] No cached pack for {} yet", shortHash(state.hash));
            }
            return;
        }

        if (repository.getPack(id) == null) {
            repository.reload();
        }
        if (repository.getPack(id) == null) {
            if (current >= 0) {
                selected.remove(current);
                persist(mc, repository, selected);
            }
            AutoApply.info("[wynnresources] Cached pack {} is not readable", shortHash(state.hash));
            return;
        }

        if (current >= 0) {
            // The saved list still points at an older hash: keep the exact slot the
            // user chose and swap the id.
            if (!selected.get(current).equals(id)) {
                selected.set(current, id);
                persist(mc, repository, selected);
            }
            if (!state.autoSelected) {
                state.autoSelected = true;
                state.save();
            }
            AutoApply.info("[wynnresources] Keeping pack {} in its saved position", shortHash(state.hash));
            return;
        }

        // No entry in the list. Only add it the first time; if the user removed it
        // from the selected list, respect that and leave it disabled.
        if (state.autoSelected || !config.autoApply) return;

        selected.add(Math.min(vanillaPosition(repository, selected), selected.size()), id);
        state.autoSelected = true;
        state.save();
        persist(mc, repository, selected);
        AutoApply.info("[wynnresources] Added pack {} above the vanilla pack", shortHash(state.hash));
    }

    /** Called after the pack file finished downloading. */
    public void onPackReady(String hash) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;

        mc.execute(() -> {
            if (!config.enabled) return;
            if (!hash.equals(state.hash)) return;

            AutoApply.info("[wynnresources] Pack {} downloaded", hash);
            AutoApply.chat(
                    "Pack " + shortHash(hash) + " downloaded",
                    ChatFormatting.GREEN,
                    "Hash: " + hash,
                    "URL: " + state.url,
                    "File: " + AutoApplyPaths.cachedPack(hash));

            // Swap the selection to the new file before the old one is cleaned.
            boolean shouldSelect = config.autoApply || manualApplyPending;
            manualApplyPending = false;
            boolean applied = shouldSelect && ensureSelected(hash);

            if (!applied) {
                cleanCache(mc, false);
                return;
            }

            // Deleting a pack that is still open fails on Windows, and packs stay
            // open until the reload finished. Clean up afterwards so the deleted
            // file also disappears from the pack screen right away.
            mc.reloadResourcePacks()
                    .whenComplete((ignored, error) -> mc.execute(() -> cleanCache(mc, false)));
        });
    }

    /** Removes packs left over from an update whose file could not be deleted. */
    public void cleanupOnStartup() {
        if (!config.enabled) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        cleanCache(mc, false);
    }

    /** Manual cache cleanup used by /wynnresources clean. */
    public void cleanCacheNow() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;

        mc.execute(() -> {
            boolean removed = cleanCache(mc, true);
            if (removed) {
                AutoApply.chat(
                        "Old cached packs deleted",
                        ChatFormatting.GREEN,
                        "Packs that are still selected are always kept.");
            } else {
                AutoApply.chat(
                        "Cache is already clean",
                        ChatFormatting.GRAY,
                        "No unused cached packs were found.");
            }
        });
    }

    /**
     * Copies the current cached pack into {@code resourcepacks/} so it can be
     * selected, shared or kept as a normal resource pack without the mod.
     */
    public void exportNow() {
        if (state.hash.isEmpty()) {
            AutoApply.warn("No pack captured yet - join Wynncraft once first");
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;

        String hash = state.hash;
        String url = state.url;
        Path source = AutoApplyPaths.cachedPack(hash);
        if (!Files.isRegularFile(source)) {
            AutoApply.chat(
                    "Pack " + shortHash(hash) + " is not downloaded yet",
                    ChatFormatting.YELLOW,
                    "Run /wynnresources apply to download it first.");
            return;
        }

        Path target = AutoApplyPaths.exportedPack(hash);
        CompletableFuture.runAsync(() -> {
            try {
                if (!Sha1.matches(source, hash)) {
                    AutoApply.warnQuiet(
                            "[wynnresources] Cached pack {} is corrupt; cannot export it",
                            shortHash(hash));
                    AutoApply.chat(
                            "Pack " + shortHash(hash) + " is corrupt - downloading it again",
                            ChatFormatting.YELLOW,
                            "Hash: " + hash);
                    if (url != null && !url.isBlank()) {
                        PackDownloader.download(url, hash);
                    }
                    return;
                }

                Files.createDirectories(target.getParent());
                Path temp = target.resolveSibling(target.getFileName() + ".part");
                int files;
                try {
                    Files.deleteIfExists(temp);
                    files = writeStandardZip(source, temp);
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException e) {
                    try {
                        Files.deleteIfExists(temp);
                    } catch (IOException ignored) {
                        // Keep the original error; the leftover .part is harmless.
                    }
                    throw e;
                }

                AutoApply.info("[wynnresources] Exported pack {} to {}", hash, target);
                mc.execute(() -> {
                    PackRepository repository = mc.getResourcePackRepository();
                    repository.reload();
                    syncOptions(mc, repository);
                    AutoApply.chat(
                            "Exported pack " + shortHash(hash) + " to resourcepacks",
                            ChatFormatting.GREEN,
                            "File: " + target,
                            "Rebuilt as a standard zip (" + files + " files).",
                            "It now appears in the resource pack screen as a normal pack.");
                });
            } catch (Exception e) {
                AutoApply.warn("[wynnresources] Could not export pack: {}", e.toString());
            }
        });
    }

    /**
     * Rebuilds a cached pack as a standard zip. Wynncraft's CDN archive has
     * stripped local headers and unusual central directory fields: Java's
     * {@link ZipFile} reads it, but 7-Zip and other normal unzip tools reject
     * it. Writing the entries through {@link ZipOutputStream} produces a plain
     * zip that every tool can extract.
     */
    private static int writeStandardZip(Path source, Path target) throws IOException {
        int files = 0;
        try (ZipFile zip = new ZipFile(source.toFile());
                ZipOutputStream out = new ZipOutputStream(
                        new BufferedOutputStream(Files.newOutputStream(target)))) {
            byte[] buffer = new byte[64 * 1024];
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.endsWith("/")) continue;

                out.putNextEntry(new ZipEntry(name));
                try (InputStream in = zip.getInputStream(entry)) {
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                }
                out.closeEntry();
                files++;
            }
        }
        return files;
    }

    /** Selects the cached pack again, keeping its current slot when possible. */
    public void applyNow() {
        if (state.hash.isEmpty()) {
            AutoApply.warn("No pack captured yet - join Wynncraft once first");
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        PackRepository repository = mc.getResourcePackRepository();
        String id = AutoApplyPackProvider.PREFIX + state.hash;

        if (repository.getPack(id) == null) {
            repository.reload();
        }
        if (repository.getPack(id) == null) {
            AutoApply.chat(
                    "Pack " + shortHash(state.hash) + " is not downloaded yet - downloading it now",
                    ChatFormatting.YELLOW,
                    "URL: " + state.url);
            manualApplyPending = true;
            PackDownloader.download(state.url, state.hash);
            return;
        }

        List<String> selected = new ArrayList<>(repository.getSelectedIds());
        selected.removeIf(entry -> entry.startsWith(AutoApplyPackProvider.PREFIX));
        selected.add(Math.min(vanillaPosition(repository, selected), selected.size()), id);
        state.autoSelected = true;
        state.save();
        persist(mc, repository, selected);
        mc.reloadResourcePacks()
                .whenComplete((ignored, error) -> mc.execute(() -> cleanCache(mc, false)));
        AutoApply.chat(
                "Pack " + shortHash(state.hash) + " applied",
                ChatFormatting.GREEN,
                "Hash: " + state.hash,
                "URL: " + state.url);
    }

    public boolean isPreloadedPackSelected() {
        return Minecraft.getInstance().getResourcePackRepository().getSelectedIds()
                .contains(AutoApplyPackProvider.PREFIX + state.hash);
    }

    public String statusLine() {
        boolean cached = !state.hash.isEmpty() && Files.isRegularFile(AutoApplyPaths.cachedPack(state.hash));
        return "enabled=" + config.enabled
                + " autoApply=" + config.autoApply
                + " autoClean=" + config.autoCleanCache
                + " keepOld=" + config.cacheKeepOld
                + " cached=" + cached
                + " selected=" + isPreloadedPackSelected()
                + " hash=" + (state.hash.isEmpty() ? "-" : shortHash(state.hash))
                + " url=" + (state.url.isEmpty() ? "-" : state.url);
    }

    /**
     * Applies the cleanup policy. Selected packs are protected, so a pack the
     * user still has enabled is never deleted behind their back.
     *
     * @param manual true for /wynnresources clean: ignore the keep-old setting
     * @return true when at least one file was deleted
     */
    private boolean cleanCache(Minecraft mc, boolean manual) {
        try {
            PackRepository repository = mc.getResourcePackRepository();

            if (!manual && !config.autoCleanCache) {
                PackCache.cleanupPartials();
                return false;
            }

            Set<String> protect = selectedHashes(repository);
            if (!state.hash.isEmpty()) {
                protect.add(state.hash);
            }

            int keepOld = manual ? 0 : config.cacheKeepOld;
            boolean removed = PackCache.prune(state.hash, keepOld, protect);
            if (removed) {
                // The repository still lists the deleted files until it rescans.
                repository.reload();
                syncOptions(mc, repository);
            }
            return removed;
        } catch (Exception e) {
            AutoApply.warnQuiet("[wynnresources] Cache cleanup failed", e);
            return false;
        }
    }

    private static Set<String> selectedHashes(PackRepository repository) {
        Set<String> hashes = new HashSet<>();
        for (String id : repository.getSelectedIds()) {
            if (id.startsWith(AutoApplyPackProvider.PREFIX)
                    && id.length() > AutoApplyPackProvider.PREFIX.length()) {
                hashes.add(id.substring(AutoApplyPackProvider.PREFIX.length()));
            }
        }
        return hashes;
    }

    /** Keeps options.resourcePacks in sync after the repository dropped ids. */
    private void syncOptions(Minecraft mc, PackRepository repository) {
        List<String> applied = List.copyOf(repository.getSelectedIds());
        if (applied.equals(mc.options.resourcePacks)) return;

        mc.options.resourcePacks.clear();
        mc.options.resourcePacks.addAll(applied);
        mc.options.save();
    }

    private boolean ensureSelected(String hash) {
        Minecraft mc = Minecraft.getInstance();
        PackRepository repository = mc.getResourcePackRepository();
        String id = AutoApplyPackProvider.PREFIX + hash;

        boolean reloaded = false;
        if (repository.getPack(id) == null) {
            repository.reload();
            reloaded = true;
        }
        if (repository.getPack(id) == null) {
            AutoApply.info("[wynnresources] Pack {} is not available to select yet", shortHash(hash));
            return false;
        }

        List<String> selected = new ArrayList<>(repository.getSelectedIds());
        int current = indexOfPreloaded(selected);

        if (current >= 0) {
            if (!state.autoSelected) {
                state.autoSelected = true;
                state.save();
            }
            if (selected.get(current).equals(id)) return reloaded;

            selected.set(current, id);
            persist(mc, repository, selected);
            return true;
        }

        // The user removed the pack from the selected list earlier; keep it off.
        if (state.autoSelected) return false;

        selected.add(Math.min(vanillaPosition(repository, selected), selected.size()), id);
        state.autoSelected = true;
        state.save();
        persist(mc, repository, selected);
        AutoApply.info("[wynnresources] Selected pack {} above the vanilla pack", shortHash(hash));
        return true;
    }

    private int indexOfPreloaded(List<String> selected) {
        for (int i = 0; i < selected.size(); i++) {
            if (selected.get(i).startsWith(AutoApplyPackProvider.PREFIX)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Index right above the vanilla pack, so custom packs ordered above it keep
     * overriding the Wynncraft pack.
     */
    private int vanillaPosition(PackRepository repository, List<String> selected) {
        int vanilla = selected.indexOf("vanilla");
        if (vanilla >= 0) return vanilla + 1;

        int lastRequired = -1;
        for (int i = 0; i < selected.size(); i++) {
            Pack other = repository.getPack(selected.get(i));
            if (other != null && other.isRequired()) {
                lastRequired = i;
            }
        }
        return lastRequired + 1;
    }

    private void persist(Minecraft mc, PackRepository repository, List<String> selected) {
        if (selected.equals(List.copyOf(repository.getSelectedIds()))) return;

        repository.setSelected(selected);

        // Store exactly what the repository accepted; it may have dropped ids
        // that are no longer available.
        List<String> applied = List.copyOf(repository.getSelectedIds());
        mc.options.resourcePacks.clear();
        mc.options.resourcePacks.addAll(applied);
        mc.options.incompatibleResourcePacks.removeIf(id -> id.startsWith(AutoApplyPackProvider.PREFIX));
        mc.options.save();
    }

    /**
     * Detects the Wynncraft pack from the push itself, not from the current
     * server entry. The server address can still be missing when the packet
     * arrives, while the CDN host is always present in the URL.
     */
    private boolean isTargetPack(String url, String hash) {
        if (!hash.isEmpty() && hash.equalsIgnoreCase(state.hash)) return true;

        String filter = config.serverFilter == null
                ? ""
                : config.serverFilter.trim().toLowerCase(Locale.ROOT);
        String host = hostOf(url);
        String lowerUrl = url.toLowerCase(Locale.ROOT);

        if (!filter.isEmpty() && (host.contains(filter) || lowerUrl.contains(filter))) {
            return true;
        }
        if (host.equals("wynncraft.com") || host.endsWith(".wynncraft.com")) {
            return true;
        }

        String previousHost = hostOf(state.url);
        if (!previousHost.isEmpty() && previousHost.equals(host)) {
            return true;
        }

        Minecraft mc = Minecraft.getInstance();
        ServerData server = mc.getCurrentServer();
        return server != null
                && !filter.isEmpty()
                && server.ip.toLowerCase(Locale.ROOT).contains(filter);
    }

    private static String hostOf(String url) {
        if (url == null || url.isBlank()) return "";

        try {
            String host = URI.create(url).getHost();
            return host == null ? "" : host.toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            return "";
        }
    }

    private static String shortHash(String hash) {
        return hash.length() > 8 ? hash.substring(0, 8) : hash;
    }
}
