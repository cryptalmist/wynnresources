package com.crypt.wynnresources;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;

public final class AutoApply {
    public static final String MOD_ID = "wynnresources";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final long LOG_MAX_BYTES = 2L * 1024 * 1024;
    private static final Object LOG_LOCK = new Object();

    private static AutoApplyConfig config;
    private static PackState state;
    private static AutoApplyService service;

    private AutoApply() {}

    public static synchronized void init() {
        if (service != null) return;

        config = AutoApplyConfig.load();
        state = PackState.load();
        service = new AutoApplyService(config, state);

        info("[wynnresources] Loaded (enabled={}, autoApply={}, autoClean={}, keepOld={})",
                config.enabled, config.autoApply, config.autoCleanCache, config.cacheKeepOld);
        info("[wynnresources] Cache: {}", AutoApplyPaths.cacheDir());
        info("[wynnresources] Log:   {}", AutoApplyPaths.logFile());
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

    /** Logs to the game log and to the mod's own log file. */
    public static void info(String message, Object... args) {
        String formatted = format(message, args);
        LOGGER.info(formatted);
        appendFile("INFO", formatted, null);
    }

    /** Logs to the game log and to chat in grey. */
    public static void log(String message, Object... args) {
        String formatted = format(message, args);
        info(formatted);
        chat(formatted, ChatFormatting.GRAY);
    }

    /** Logs to the game log and to chat in green. */
    public static void success(String message, Object... args) {
        String formatted = format(message, args);
        info(formatted);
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
        appendFile("WARN", formatted, error);
        chat(formatted, ChatFormatting.RED);
    }

    /**
     * Like {@link #warn(String, Object...)} but without a chat message. Used for
     * expected noise such as a cache file that cannot be deleted yet.
     */
    public static void warnQuiet(String message, Object... args) {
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
        appendFile("WARN", formatted, error);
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
        appendFile("INFO", formatted, null);

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        mc.execute(() -> {
            if (mc.player == null || mc.gui == null) return;
            mc.gui.setOverlayMessage(Component.literal(formatted).withStyle(ChatFormatting.GOLD), false);
        });
    }

    /**
     * Appends to {@code wynnresources/wynnresources.log}. Failures here are
     * ignored on purpose: logging must never break the mod.
     */
    private static void appendFile(String level, String message, Throwable error) {
        Path file = AutoApplyPaths.logFile();
        synchronized (LOG_LOCK) {
            try {
                Files.createDirectories(file.getParent());
                rotateLog(file);

                StringBuilder entry = new StringBuilder(128);
                entry.append('[')
                        .append(LocalDateTime.now().format(LOG_TIME))
                        .append("] [")
                        .append(level)
                        .append("] ")
                        .append(message)
                        .append(System.lineSeparator());

                if (error != null) {
                    StringWriter stack = new StringWriter();
                    error.printStackTrace(new PrintWriter(stack));
                    entry.append(stack);
                    if (!stack.toString().endsWith(System.lineSeparator())) {
                        entry.append(System.lineSeparator());
                    }
                }

                Files.writeString(
                        file,
                        entry,
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND);
            } catch (Exception ignored) {
                // Never let a full disk or locked log file break the game.
            }
        }
    }

    private static void rotateLog(Path file) throws java.io.IOException {
        if (Files.isRegularFile(file) && Files.size(file) > LOG_MAX_BYTES) {
            Files.move(
                    file,
                    file.resolveSibling(file.getFileName() + ".1"),
                    StandardCopyOption.REPLACE_EXISTING);
        }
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
            if (mc.gui == null) return;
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
