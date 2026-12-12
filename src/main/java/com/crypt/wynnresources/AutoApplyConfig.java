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
    public boolean checkForUpdates = true;
    public boolean logProgress = true;
    public String serverFilter = "wynncraft.com";

    public static AutoApplyConfig load() {
        if (!Files.isRegularFile(PATH)) {
            AutoApplyConfig config = new AutoApplyConfig();
            config.save();
            return config;
        }

        try (var reader = Files.newBufferedReader(PATH)) {
            AutoApplyConfig config = GSON.fromJson(reader, AutoApplyConfig.class);
            return config == null ? new AutoApplyConfig() : config;
        } catch (Exception e) {
            AutoApply.LOGGER.warn("[wynnresources] Failed to read config, using defaults", e);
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
            AutoApply.LOGGER.warn("[wynnresources] Failed to save config", e);
        }
    }
}
