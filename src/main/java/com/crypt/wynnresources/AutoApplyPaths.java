package com.crypt.wynnresources;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;

public final class AutoApplyPaths {
    private AutoApplyPaths() {}

    public static Path cacheDir() {
        return FabricLoader.getInstance().getGameDir().resolve("wynnresources");
    }

    public static Path cachedPack(String hash) {
        return cacheDir().resolve(hash + ".zip");
    }

    /** Destination for /wynnresources export: a normal pack zip in resourcepacks/. */
    public static Path exportedPack(String hash) {
        String shortHash = hash.length() > 8 ? hash.substring(0, 8) : hash;
        return FabricLoader.getInstance()
                .getGameDir()
                .resolve("resourcepacks")
                .resolve("Wynncraft Resource Pack (" + shortHash + ").zip");
    }

    /** Plain-text log next to the cache, so users do not have to dig through latest.log. */
    public static Path logFile() {
        return cacheDir().resolve("wynnresources.log");
    }
}
