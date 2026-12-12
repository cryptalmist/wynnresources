package com.crypt.wynnresources.mixin;

import com.crypt.wynnresources.AutoApply;
import net.minecraft.client.ResourceLoadStateTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ResourceLoadStateTracker.class)
public abstract class ResourceLoadStateTrackerMixin {
    @Inject(method = "finishReload()V", at = @At("RETURN"))
    private void autoapply$onReloadFinished(CallbackInfo ci) {
        AutoApply.service().onResourceReloadFinished();
    }
}
