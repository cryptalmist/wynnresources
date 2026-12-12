package com.crypt.autoapply;

import com.crypt.autoapply.command.AutoApplyCommand;
import net.fabricmc.api.ClientModInitializer;

public final class AutoApplyMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        AutoApply.init();
        AutoApplyCommand.register();
    }
}
