package com.crypt.wynnresources;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;

public final class AutoApplyPackProvider implements RepositorySource {
    public static final String PREFIX = "wynnresources_preloaded/";

    private static final PackSelectionConfig SELECTION =
            new PackSelectionConfig(false, Pack.Position.TOP, false);
    private static final PackSource SOURCE =
            PackSource.create(component -> component.copy().append(Component.literal(" (WynnResources)")), true);

    @Override
    public void loadPacks(Consumer<Pack> onLoad) {
        Path dir = AutoApplyPaths.cacheDir();
        if (!Files.isDirectory(dir)) return;

        try (Stream<Path> paths = Files.list(dir)) {
            paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".zip"))
                    .forEach(path -> loadPack(path, onLoad));
        } catch (Exception e) {
            AutoApply.warn("[wynnresources] Failed to list cached packs", e);
        }
    }

    private void loadPack(Path path, Consumer<Pack> onLoad) {
        String fileName = path.getFileName().toString();
        String hash = fileName.substring(0, fileName.length() - 4);
        if (!isSha1(hash)) return;

        PackLocationInfo location = new PackLocationInfo(
                PREFIX + hash,
                Component.literal("Wynncraft Pack (WynnResources)"),
                SOURCE,
                Optional.empty());

        Pack pack = Pack.readMetaAndCreate(
                location,
                new FilePackResources.FileResourcesSupplier(path),
                PackType.CLIENT_RESOURCES,
                SELECTION);

        if (pack == null) {
            AutoApply.warn("[wynnresources] Failed to load cached pack {}", fileName);
            return;
        }

        if (isWynncraftPack(pack)) {
            onLoad.accept(pack);
        } else {
            AutoApply.warn("[wynnresources] Cached pack {} is not a Wynncraft pack, ignoring", fileName);
        }
    }

    public static boolean isWynncraftPack(Pack pack) {
        return pack.getDescription().getString().contains("Wynncraft Resource Pack");
    }

    private static boolean isSha1(String value) {
        if (value.length() != 40) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) return false;
        }
        return true;
    }
}
