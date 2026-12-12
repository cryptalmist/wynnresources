package com.crypt.wynnresources;

import com.crypt.wynnresources.command.AutoApplyCommand;
import net.fabricmc.api.ClientModInitializer;

public final class AutoApplyMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        AutoApply.init();
        AutoApplyCommand.register();
    }
}
