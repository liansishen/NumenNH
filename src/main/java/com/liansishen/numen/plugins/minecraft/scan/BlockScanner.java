package com.liansishen.numen.plugins.minecraft.scan;

import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;

/**
 * 1.7.10 地形只读原语：绝不触发区块加载或生成。
 */
public final class BlockScanner {

    private BlockScanner() {}

    public static Chunk loadedChunk(World level, int cx, int cz) {
        if (!(level instanceof WorldServer serverLevel) || serverLevel.theChunkProviderServer == null) {
            return null;
        }
        if (!serverLevel.theChunkProviderServer.chunkExists(cx, cz)) {
            return null;
        }
        return serverLevel.theChunkProviderServer.provideChunk(cx, cz);
    }

    public record Hit(BlockPos pos, BlockState17 state, double distance) {}
}
