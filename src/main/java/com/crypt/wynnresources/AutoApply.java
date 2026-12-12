package com.crypt.wynnresources;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;

public final class AutoApply {
    public static final String MOD_ID = "wynnresources";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static AutoApplyConfig config;
    private static PackState state;
    private static AutoApplyService service;

    private AutoApply() {}

    public static synchronized void init() {
        if (service != null) return;

        config = AutoApplyConfig.load();
        state = PackState.load();
        service = new AutoApplyService(config, state);

        LOGGER.info(
                "[wynnresources] Loaded (enabled={}, autoApply={}, checkForUpdates={})",
                config.enabled,
                config.autoApply,
                config.checkForUpdates);
    }

    public static synchronized AutoApplyService service() {
        if (service == null) init();
        return service;
    }

    public static AutoApplyConfig config() {
        service();
        return config;
    }

    public static PackState state() {
        service();
        return state;
    }

    /** Logs to the game log and to chat (when a player is in a world). */
    public static void log(String message, Object... args) {
        String formatted = format(message, args);
        LOGGER.info(formatted);
        chat(formatted);
    }

    /** Logs a warning to the game log and to chat. The last argument may be a Throwable. */
    public static void warn(String message, Object... args) {
        Object[] formatArgs = args;
        Throwable error = null;
        if (args.length > 0 && args[args.length - 1] instanceof Throwable throwable) {
            error = throwable;
            formatArgs = Arrays.copyOf(args, args.length - 1);
        }

        String formatted = format(message, formatArgs);
        if (error != null) {
            LOGGER.warn(formatted, error);
        } else {
            LOGGER.warn(formatted);
        }
        chat(formatted);
    }

    /** Logs progress to the game log and shows it on the action bar instead of spamming chat. */
    public static void progress(String message, Object... args) {
        String formatted = format(message, args);
        LOGGER.info(formatted);

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        mc.execute(() -> {
            if (mc.player == null || mc.gui == null) return;
            mc.gui.setOverlayMessage(Component.literal(formatted), false);
        });
    }

    private static void chat(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;

        mc.execute(() -> {
            if (mc.player == null || mc.gui == null) return;
            mc.gui.getChat().addMessage(Component.literal(text));
        });
    }

    private static String format(String message, Object... args) {
        if (args.length == 0) return message;

        StringBuilder builder = new StringBuilder();
        int arg = 0;
        for (int i = 0; i < message.length(); i++) {
            char c = message.charAt(i);
            if (c == '{' && i + 1 < message.length() && message.charAt(i + 1) == '}' && arg < args.length) {
                builder.append(args[arg++]);
                i++;
            } else {
                builder.append(c);
            }
        }
        return builder.toString();
    }
}
