package com.crypt.wynnresources;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class AutoApplyConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("wynnresources.json");

    public boolean enabled = true;
    public boolean autoApply = true;
    /** Show the download toast and write progress lines to the mod log. */
    public boolean logProgress = true;
    public String serverFilter = "wynncraft.com";
    /** Delete old cached pack versions automatically. */
    public boolean autoCleanCache = true;
    /** How many older pack versions to keep when cleaning (0 = only the current one). */
    public int cacheKeepOld = 0;

    public static AutoApplyConfig load() {
        if (!Files.isRegularFile(PATH)) {
            AutoApplyConfig config = new AutoApplyConfig();
            config.save();
            return config;
        }

        try (var reader = Files.newBufferedReader(PATH)) {
            AutoApplyConfig config = GSON.fromJson(reader, AutoApplyConfig.class);
            if (config == null) return new AutoApplyConfig();
            if (config.cacheKeepOld < 0) config.cacheKeepOld = 0;
            return config;
        } catch (Exception e) {
            AutoApply.warn("[wynnresources] Failed to read config, using defaults", e);
            return new AutoApplyConfig();
        }
    }

    public void save() {
        try {
            Files.createDirectories(PATH.getParent());
            try (var writer = Files.newBufferedWriter(PATH)) {
                GSON.toJson(this, writer);
            }
        } catch (IOException e) {
            AutoApply.warn("[wynnresources] Failed to save config", e);
        }
    }
}
