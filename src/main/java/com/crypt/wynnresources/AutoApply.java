package com.crypt.wynnresources;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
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

        LOGGER.info("[wynnresources] Loaded (enabled={}, autoApply={})", config.enabled, config.autoApply);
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

    /** Logs to the game log only, without spamming chat. */
    public static void info(String message, Object... args) {
        LOGGER.info(format(message, args));
    }

    /** Logs to the game log and to chat in grey. */
    public static void log(String message, Object... args) {
        String formatted = format(message, args);
        LOGGER.info(formatted);
        chat(formatted, ChatFormatting.GRAY);
    }

    /** Logs to the game log and to chat in green. */
    public static void success(String message, Object... args) {
        String formatted = format(message, args);
        LOGGER.info(formatted);
        chat(formatted, ChatFormatting.GREEN);
    }

    /** Logs a warning to the game log and to chat in red. The last argument may be a Throwable. */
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
        chat(formatted, ChatFormatting.RED);
    }

    /**
     * Short chat line with optional extra info shown when hovering it with the
     * mouse. Hover lines can contain the full hash, pack URL or cache path.
     */
    public static void chat(String text, ChatFormatting color, String... hoverLines) {
        MutableComponent message = Component.literal(text);
        if (hoverLines.length > 0) {
            message.withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(hover(hoverLines))));
        }
        send(message.withStyle(color));
    }

    /** Logs progress to the game log and shows it on the action bar instead of spamming chat. */
    public static void progress(String message, Object... args) {
        String formatted = format(message, args);
        LOGGER.info(formatted);

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        mc.execute(() -> {
            if (mc.player == null || mc.gui == null) return;
            mc.gui.setOverlayMessage(Component.literal(formatted).withStyle(ChatFormatting.GOLD), false);
        });
    }

    private static Component hover(String... lines) {
        MutableComponent text = Component.empty();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) text.append(Component.literal("\n"));
            text.append(Component.literal(lines[i]).withStyle(ChatFormatting.GRAY));
        }
        return text;
    }

    private static Component prefixed(Component message) {
        return Component.literal("[")
                .withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.literal("WynnResources").withStyle(ChatFormatting.GOLD))
                .append(Component.literal("] ").withStyle(ChatFormatting.DARK_GRAY))
                .append(message);
    }

    private static void send(Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;

        mc.execute(() -> {
            if (mc.player == null || mc.gui == null) return;
            mc.gui.getChat().addMessage(prefixed(message));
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
