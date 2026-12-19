package com.dwinovo.numen.api.permission;

import java.util.UUID;

import net.minecraft.world.WorldServer;

import com.dwinovo.numen.api.compat.BlockPos;

@FunctionalInterface
public interface BlockOwner {

    Claims around(WorldServer level, BlockPos center, int chunkRadius);

    @FunctionalInterface
    interface Claims {

        UUID ownerAt(BlockPos pos);
    }
}
