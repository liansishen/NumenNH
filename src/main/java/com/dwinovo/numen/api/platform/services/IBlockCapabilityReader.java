package com.dwinovo.numen.api.platform.services;

import net.minecraft.world.World;

import com.dwinovo.numen.api.compat.BlockPos;

public interface IBlockCapabilityReader {

    BlockStorageReading read(World world, BlockPos pos);
}
