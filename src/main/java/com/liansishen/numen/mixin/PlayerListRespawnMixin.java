package com.liansishen.numen.mixin;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ItemInWorldManager;
import net.minecraft.server.management.ServerConfigurationManager;
import net.minecraft.world.WorldServer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.liansishen.numen.api.entity.NumenPlayer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.authlib.GameProfile;

/**
 * 拦截 {@link ServerConfigurationManager#respawnPlayer} 中的 {@code new EntityPlayerMP(...)}，
 * 确保 {@link NumenPlayer} 重生后仍是 {@link NumenPlayer}，同时不干扰其他模组的假人重生。
 */
@Mixin(ServerConfigurationManager.class)
public abstract class PlayerListRespawnMixin {

    @WrapOperation(
        method = "respawnPlayer",
        at = @At(
            value = "NEW",
            target = "(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/world/WorldServer;"
                + "Lcom/mojang/authlib/GameProfile;Lnet/minecraft/server/management/ItemInWorldManager;)"
                + "Lnet/minecraft/entity/player/EntityPlayerMP;"))
    private EntityPlayerMP numen$respawnedBody(MinecraftServer server, WorldServer world, GameProfile profile,
        ItemInWorldManager itemInWorldManager, Operation<EntityPlayerMP> original,
        @Local(argsOnly = true) EntityPlayerMP died) {
        if (died instanceof NumenPlayer) {
            return new NumenPlayer(server, world, profile, itemInWorldManager);
        }
        return original.call(server, world, profile, itemInWorldManager);
    }
}
