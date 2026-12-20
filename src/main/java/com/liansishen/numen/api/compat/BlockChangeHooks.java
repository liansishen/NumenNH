package com.liansishen.numen.api.compat;

import java.util.ArrayDeque;
import java.util.Deque;

import net.minecraft.block.Block;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

/**
 * 服务端方块变更钩子分发器（供 {@code ServerLevelBlockChangeMixin} 调用，避免在 Mixin 类内放置静态非私有字段）。
 */
public final class BlockChangeHooks {

    @FunctionalInterface
    public interface Listener {

        void onBlockChange(WorldServer world, BlockPos pos, BlockState17 oldState, BlockState17 newState);
    }

    private static volatile Listener listener;
    private static final ThreadLocal<Deque<BlockState17>> BEFORE_STACK = ThreadLocal.withInitial(ArrayDeque::new);

    private BlockChangeHooks() {}

    public static void setListener(Listener l) {
        listener = l;
    }

    public static boolean hasListener() {
        return listener != null;
    }

    public static void captureBefore(World world, Chunk chunk, int x, int y, int z) {
        if (world == null || world.isRemote || listener == null || !(world instanceof WorldServer)) {
            return;
        }
        BlockState17 before;
        if (chunk == null || y < 0 || y >= 256) {
            before = BlockState17.AIR;
        } else {
            int lx = x & 15;
            int lz = z & 15;
            before = BlockState17.of(chunk.getBlock(lx, y, lz), chunk.getBlockMetadata(lx, y, lz));
        }
        BEFORE_STACK.get().push(before);
    }

    public static void notifyAfter(World world, int x, int y, int z, Block blockIn, int metadataIn) {
        if (world == null || world.isRemote) {
            return;
        }
        Deque<BlockState17> stack = BEFORE_STACK.get();
        if (stack.isEmpty()) {
            return;
        }
        BlockState17 before = stack.pop();
        Listener active = listener;
        if (active == null || !(world instanceof WorldServer server)) {
            return;
        }
        BlockState17 after = BlockState17.of(blockIn, metadataIn);
        if (!before.equals(after)) {
            active.onBlockChange(server, new BlockPos(x, y, z), before, after);
        }
    }
}
