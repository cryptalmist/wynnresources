package com.crypt.wynnresources.command;

import com.crypt.wynnresources.AutoApply;
import com.crypt.wynnresources.AutoApplyService;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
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
                                .executes(context -> setAutoApply(context.getSource(), true)))
                        .then(ClientCommandManager.literal("manual")
                                .executes(context -> setAutoApply(context.getSource(), false)))
                        .then(ClientCommandManager.literal("check")
                                .executes(context -> check(context.getSource())))));
    }

    private static int status(FabricClientCommandSource source) {
        source.sendFeedback(Component.literal("[wynnresources] " + AutoApply.service().statusLine()));
        return 1;
    }

    private static int setEnabled(FabricClientCommandSource source, boolean value) {
        AutoApply.config().enabled = value;
        AutoApply.config().save();
        source.sendFeedback(Component.literal("[wynnresources] enabled=" + value));
        return 1;
    }

    private static int setAutoApply(FabricClientCommandSource source, boolean value) {
        AutoApply.config().autoApply = value;
        AutoApply.config().save();
        source.sendFeedback(Component.literal("[wynnresources] autoApply=" + value));
        return 1;
    }

    private static int check(FabricClientCommandSource source) {
        AutoApplyService service = AutoApply.service();
        if (AutoApply.state().url.isEmpty()) {
            source.sendFeedback(Component.literal("[wynnresources] No pack URL captured yet - join Wynncraft once."));
            return 0;
        }
        UpdateCheckerAccess.check();
        source.sendFeedback(Component.literal("[wynnresources] Checking the pack URL, see the game log."));
        return 1;
    }

    private static final class UpdateCheckerAccess {
        private static void check() {
            com.crypt.wynnresources.UpdateChecker.checkAsync(AutoApply.state().url, AutoApply.state());
        }
    }
}
