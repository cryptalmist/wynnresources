package com.crypt.wynnresources;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class AutoApplyService {
    private final AutoApplyConfig config;
    private final PackState state;
    private boolean serverHasResourcePack = false;

    public AutoApplyService(AutoApplyConfig config, PackState state) {
        this.config = config;
        this.state = state;

        if (config.enabled && config.checkForUpdates && !state.url.isEmpty()) {
            UpdateChecker.checkAsync(state.url, state);
        }
    }

    public boolean onResourcePackPush(UUID id, String url, String hash, boolean required) {
        Minecraft mc = Minecraft.getInstance();
        if (!config.enabled) return false;

        ServerData server = mc.getCurrentServer();
        String address = server != null ? server.ip : "";
        if (!isTargetServer(address)) {
            AutoApply.log("[wynnresources] Not a target server ({}), clearing preloaded pack", address);
            removePreloadedPack();
            serverHasResourcePack = false;
            return false;
        }

        boolean changed = !hash.equals(state.hash) || !url.equals(state.url);
        state.packId = id.toString();
        state.url = url;
        state.hash = hash;
        if (changed) {
            state.etag = "";
            state.contentLength = -1;
            state.lastChecked = 0;
            AutoApply.log("[wynnresources] Captured server pack hash={} required={}", hash, required);
        }
        state.save();
        PackCache.prune(hash);

        Path cached = AutoApplyPaths.cachedPack(hash);
        boolean cachedValid = Files.isRegularFile(cached) && Sha1.matches(cached, hash);
        boolean selected = isPackSelected(hash);

        if (cachedValid && selected && config.autoApply) {
            AutoApply.log("[wynnresources] Cached pack is already selected, cancelling server pack push");
            serverHasResourcePack = false;
            return true;
        }

        if (!cachedValid) {
            AutoApply.log("[wynnresources] Pack {} is not cached yet, letting Minecraft download it", hash);
            PackDownloader.download(url, hash);
        } else if (!selected) {
            AutoApply.log("[wynnresources] Cached pack {} is available, selecting it for next launch", hash);
            selectPack(hash, false);
        }

        serverHasResourcePack = true;
        return false;
    }

    public void preload() {
        if (!config.enabled) return;
        preloadInternal();
    }

    public void onServerPackCleared() {
        if (!config.enabled) return;

        Minecraft mc = Minecraft.getInstance();
        PackRepository repository = mc.getResourcePackRepository();
        repository.reload();

        boolean changed = preloadInternal();
        if (!changed) {
            AutoApply.log("[wynnresources] No preload change after disconnect");
            return;
        }

        if (serverHasResourcePack) {
            AutoApply.log("[wynnresources] A server pack reload is pending, Minecraft will apply the change");
            return;
        }

        AutoApply.log("[wynnresources] Reloading resource packs to apply the preloaded pack");
        mc.reloadResourcePacks();
        serverHasResourcePack = false;
    }

    public void onResourceReloadFinished() {
        if (!config.enabled) return;
        if (isWynncraftPackActive()) {
            AutoApply.log("[wynnresources] Resource reload finished with the Wynncraft pack active");
        }
    }

    public boolean isWynncraftPackActive() {
        return Minecraft.getInstance().getResourcePackRepository().getSelectedPacks().stream()
                .anyMatch(AutoApplyPackProvider::isWynncraftPack);
    }

    public String statusLine() {
        return "enabled=" + config.enabled
                + " autoApply=" + config.autoApply
                + " hash=" + (state.hash.isEmpty() ? "-" : state.hash)
                + " url=" + (state.url.isEmpty() ? "-" : state.url);
    }

    private boolean isTargetServer(String address) {
        String filter = config.serverFilter == null ? "" : config.serverFilter.toLowerCase(Locale.ROOT);
        return !filter.isEmpty() && address.toLowerCase(Locale.ROOT).contains(filter);
    }

    private boolean isPackSelected(String hash) {
        return Minecraft.getInstance().getResourcePackRepository().getSelectedIds()
                .contains(AutoApplyPackProvider.PREFIX + hash);
    }

    private boolean preloadInternal() {
        Minecraft mc = Minecraft.getInstance();
        PackRepository repository = mc.getResourcePackRepository();
        List<String> selected = new ArrayList<>(repository.getSelectedIds());

        int previousPosition = -1;
        for (int i = 0; i < selected.size(); i++) {
            if (selected.get(i).startsWith(AutoApplyPackProvider.PREFIX)) {
                previousPosition = i;
                break;
            }
        }
        boolean anyRemoved = selected.removeIf(id -> id.startsWith(AutoApplyPackProvider.PREFIX));

        if (state.hash.isEmpty()) {
            if (anyRemoved) persist(mc, repository, selected);
            return anyRemoved;
        }

        Pack pack = repository.getPack(AutoApplyPackProvider.PREFIX + state.hash);
        if (pack == null) {
            if (anyRemoved) persist(mc, repository, selected);
            AutoApply.log("[wynnresources] Cached pack {} is not available to preload", state.hash);
            return anyRemoved;
        }

        int position = vanillaPosition(repository, selected);
        if (previousPosition > position) {
            position = previousPosition;
        }
        position = Math.max(0, Math.min(position, selected.size()));
        selected.add(position, pack.getId());

        if (selected.equals(List.copyOf(repository.getSelectedIds()))) return false;
        persist(mc, repository, selected);
        return true;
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

    private boolean selectPack(String hash, boolean reload) {
        Minecraft mc = Minecraft.getInstance();
        PackRepository repository = mc.getResourcePackRepository();
        String id = AutoApplyPackProvider.PREFIX + hash;

        if (repository.getPack(id) == null) {
            repository.reload();
        }
        if (repository.getPack(id) == null) return false;

        List<String> selected = new ArrayList<>(repository.getSelectedIds());
        selected.removeIf(entry -> entry.startsWith(AutoApplyPackProvider.PREFIX));
        selected.add(Math.min(vanillaPosition(repository, selected), selected.size()), id);
        persist(mc, repository, selected);

        if (reload) {
            mc.reloadResourcePacks();
        }
        return true;
    }

    private void removePreloadedPack() {
        Minecraft mc = Minecraft.getInstance();
        PackRepository repository = mc.getResourcePackRepository();
        List<String> selected = new ArrayList<>(repository.getSelectedIds());
        if (!selected.removeIf(id -> id.startsWith(AutoApplyPackProvider.PREFIX))) return;
        persist(mc, repository, selected);
    }

    private void persist(Minecraft mc, PackRepository repository, List<String> selected) {
        repository.setSelected(selected);

        mc.options.resourcePacks.clear();
        mc.options.resourcePacks.addAll(selected);
        mc.options.incompatibleResourcePacks.removeIf(id -> id.startsWith(AutoApplyPackProvider.PREFIX));
        mc.options.save();
    }
}
