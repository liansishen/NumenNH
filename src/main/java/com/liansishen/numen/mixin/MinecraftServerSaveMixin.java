package com.liansishen.numen.mixin;

import net.minecraft.server.MinecraftServer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.liansishen.numen.api.platform.ServerLifecycle;

/**
 * 在服务端每次执行 {@link MinecraftServer#saveAllWorlds} 后通知 {@link ServerLifecycle#fireSaved} 收口 SQLite。
 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerSaveMixin {

    @Inject(method = "saveAllWorlds", at = @At("TAIL"))
    private void numen$afterSaveAllWorlds(boolean dontLog, CallbackInfo ci) {
        ServerLifecycle.fireSaved((MinecraftServer) (Object) this);
    }
}
