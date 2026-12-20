package com.liansishen.numen.api.platform.services;

import net.minecraft.world.World;

import com.liansishen.numen.api.compat.BlockPos;

public interface IBlockCapabilityReader {

    BlockStorageReading read(World world, BlockPos pos);
}
