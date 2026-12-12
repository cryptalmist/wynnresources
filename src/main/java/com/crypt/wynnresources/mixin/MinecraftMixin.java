package com.crypt.wynnresources.mixin;

import com.crypt.wynnresources.AutoApply;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(
            method = "<init>(Lnet/minecraft/client/main/GameConfig;)V",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/Options;loadSelectedResourcePacks(Lnet/minecraft/server/packs/repository/PackRepository;)V",
                            shift = At.Shift.AFTER))
    private void autoapply$afterLoadSelectedResourcePacks(CallbackInfo ci) {
        AutoApply.service().preload();
    }

    @Inject(
            method = "clearDownloadedResourcePacks()V",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/resources/server/DownloadedPackSource;cleanupAfterDisconnect()V",
                            shift = At.Shift.AFTER))
    private void autoapply$afterClearDownloadedResourcePacks(CallbackInfo ci) {
        AutoApply.service().onServerPackCleared();
    }
}
