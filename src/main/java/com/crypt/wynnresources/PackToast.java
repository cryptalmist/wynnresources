package com.crypt.wynnresources;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Download feedback that looks like vanilla's server pack download toast:
 * a system toast whose description is updated with the progress.
 */
public final class PackToast {
    private static final SystemToast.SystemToastId ID = new SystemToast.SystemToastId(5000L);
    private static final Component TITLE = Component.literal("Wynncraft resource pack");

    private PackToast() {}

    public static void start() {
        show("Starting download...");
    }

    public static void progress(long read, long total) {
        String description;
        if (total > 0) {
            long percent = Math.min(100L, read * 100L / total);
            description = percent + "%  " + bytes(read) + " / " + bytes(total);
        } else {
            description = bytes(read) + " downloaded";
        }
        show(description);
    }

    public static void complete(String hash) {
        show("Downloaded " + shortHash(hash));
    }

    public static void failed() {
        show("Download failed - see the chat log");
    }

    private static void show(String description) {
        if (!AutoApply.config().logProgress) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;

        mc.execute(() -> {
            // The manager only exists once the client finished initialising.
            if (mc.getToastManager() == null) return;
            SystemToast.addOrUpdate(
                    mc.getToastManager(), ID, TITLE, Component.literal(description));
        });
    }

    private static String bytes(long value) {
        if (value < 1024L) return value + " B";

        double kb = value / 1024.0;
        if (kb < 1024.0) return String.format(Locale.ROOT, "%.1f KB", kb);

        return String.format(Locale.ROOT, "%.1f MB", kb / 1024.0);
    }

    private static String shortHash(String hash) {
        return hash.length() > 8 ? hash.substring(0, 8) : hash;
    }
}
