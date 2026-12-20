package com.liansishen.numen.api.sdk;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.McRegistries;

@Doc("One block in the world.")
public record BlockAt(@Doc("Its id, minecraft:iron_ore.") String name, @Doc("Its cell.") BlockPos pos) {

    public static BlockAt of(BlockPos pos, BlockState17 state) {
        return new BlockAt(McRegistries.blockId(state.block()), pos.immutable());
    }
}
