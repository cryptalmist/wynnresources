package com.crypt.wynnresources;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class PackState {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("wynnresources-state.json");

    public String packId = "";
    public String url = "";
    public String hash = "";
    /** True once the pack has been put in the selected list. Lets a manual "off" stick. */
    public boolean autoSelected = false;

    public static PackState load() {
        if (!Files.isRegularFile(PATH)) return new PackState();

        try (var reader = Files.newBufferedReader(PATH)) {
            PackState state = GSON.fromJson(reader, PackState.class);
            return state == null ? new PackState() : state;
        } catch (Exception e) {
            AutoApply.warn("[wynnresources] Failed to read pack state, starting fresh", e);
            return new PackState();
        }
    }

    public void save() {
        try {
            Files.createDirectories(PATH.getParent());
            try (var writer = Files.newBufferedWriter(PATH)) {
                GSON.toJson(this, writer);
            }
        } catch (IOException e) {
            AutoApply.warn("[wynnresources] Failed to save pack state", e);
        }
    }
}
