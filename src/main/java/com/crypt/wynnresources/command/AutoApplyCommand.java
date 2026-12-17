package com.crypt.wynnresources.command;

import com.crypt.wynnresources.AutoApply;
import com.crypt.wynnresources.AutoApplyPaths;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

public final class AutoApplyCommand {
    private AutoApplyCommand() {}

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("wynnresources")
                        .executes(context -> status(context.getSource()))
                        .then(ClientCommandManager.literal("status")
                                .executes(context -> status(context.getSource())))
                        .then(ClientCommandManager.literal("enable")
                                .executes(context -> setEnabled(context.getSource(), true)))
                        .then(ClientCommandManager.literal("disable")
                                .executes(context -> setEnabled(context.getSource(), false)))
                        .then(ClientCommandManager.literal("apply")
                                .executes(context -> apply(context.getSource())))
                        .then(ClientCommandManager.literal("export")
                                .executes(context -> export(context.getSource())))
                        .then(ClientCommandManager.literal("manual")
                                .executes(context -> setAutoApply(context.getSource(), false)))
                        .then(ClientCommandManager.literal("auto")
                                .executes(context -> setAutoApply(context.getSource(), true)))
                        .then(ClientCommandManager.literal("clean")
                                .executes(context -> clean(context.getSource())))
                        .then(ClientCommandManager.literal("autoclean")
                                .then(ClientCommandManager.literal("on")
                                        .executes(context -> setAutoClean(context.getSource(), true)))
                                .then(ClientCommandManager.literal("off")
                                        .executes(context -> setAutoClean(context.getSource(), false))))
                        .then(ClientCommandManager.literal("keep")
                                .then(ClientCommandManager.argument(
                                                "count", IntegerArgumentType.integer(0, 99))
                                        .executes(context -> setKeep(
                                                context.getSource(),
                                                IntegerArgumentType.getInteger(context, "count")))))
                        .then(ClientCommandManager.literal("log")
                                .executes(context -> logPath(context.getSource())))));
    }

    private static int status(FabricClientCommandSource source) {
        feedback(source, AutoApply.service().statusLine(), ChatFormatting.GRAY);
        return 1;
    }

    private static int setEnabled(FabricClientCommandSource source, boolean value) {
        AutoApply.config().enabled = value;
        AutoApply.config().save();
        feedback(source, "enabled=" + value, value ? ChatFormatting.GREEN : ChatFormatting.RED);
        return 1;
    }

    private static int setAutoApply(FabricClientCommandSource source, boolean value) {
        AutoApply.config().autoApply = value;
        AutoApply.config().save();
        feedback(source, "autoApply=" + value, value ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
        return 1;
    }

    private static int apply(FabricClientCommandSource source) {
        AutoApply.service().applyNow();
        return 1;
    }

    private static int export(FabricClientCommandSource source) {
        AutoApply.service().exportNow();
        return 1;
    }

    private static int clean(FabricClientCommandSource source) {
        AutoApply.service().cleanCacheNow();
        return 1;
    }

    private static int setAutoClean(FabricClientCommandSource source, boolean value) {
        AutoApply.config().autoCleanCache = value;
        AutoApply.config().save();
        feedback(
                source,
                "autoCleanCache=" + value + (value ? " (keeps " + AutoApply.config().cacheKeepOld + " old)" : ""),
                value ? ChatFormatting.GREEN : ChatFormatting.YELLOW);
        return 1;
    }

    private static int setKeep(FabricClientCommandSource source, int count) {
        AutoApply.config().cacheKeepOld = count;
        AutoApply.config().save();
        feedback(
                source,
                "cacheKeepOld=" + count + " (plus the pack in use)",
                ChatFormatting.GREEN);
        return 1;
    }

    private static int logPath(FabricClientCommandSource source) {
        feedback(source, "Log: " + AutoApplyPaths.logFile(), ChatFormatting.GRAY);
        return 1;
    }

    private static void feedback(FabricClientCommandSource source, String text, ChatFormatting color) {
        source.sendFeedback(Component.literal("[")
                .withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.literal("WynnResources").withStyle(ChatFormatting.GOLD))
                .append(Component.literal("] ").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.literal(text).withStyle(color)));
    }
}
