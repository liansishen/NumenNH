package com.liansishen.numen.mixin;

import net.minecraft.block.Block;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.liansishen.numen.api.compat.BlockChangeHooks;

/**
 * 监听服务端 {@code World.setBlock} 中 {@code Chunk.func_150807_a} 调用点前后的方块变更，
 * 转发给 {@link BlockChangeHooks} 更新搜索索引；无监听者时仅一次 volatile 读取。
 */
@Mixin(World.class)
public abstract class ServerLevelBlockChangeMixin {

    @Shadow
    public boolean isRemote;

    @Shadow
    public abstract Chunk getChunkFromChunkCoords(int chunkX, int chunkZ);

    @Inject(
        method = "setBlock(IIILnet/minecraft/block/Block;II)Z",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/chunk/Chunk;func_150807_a(IIILnet/minecraft/block/Block;I)Z",
            shift = At.Shift.BEFORE))
    private void numen$captureBefore(int x, int y, int z, Block blockIn, int metadataIn, int flags,
        CallbackInfoReturnable<Boolean> cir) {
        if (!this.isRemote && BlockChangeHooks.hasListener()) {
            BlockChangeHooks.captureBefore((World) (Object) this, getChunkFromChunkCoords(x >> 4, z >> 4), x, y, z);
        }
    }

    @Inject(
        method = "setBlock(IIILnet/minecraft/block/Block;II)Z",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/chunk/Chunk;func_150807_a(IIILnet/minecraft/block/Block;I)Z",
            shift = At.Shift.AFTER))
    private void numen$notifyAfter(int x, int y, int z, Block blockIn, int metadataIn, int flags,
        CallbackInfoReturnable<Boolean> cir) {
        if (!this.isRemote) {
            BlockChangeHooks.notifyAfter((World) (Object) this, x, y, z, blockIn, metadataIn);
        }
    }
}
