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
}
