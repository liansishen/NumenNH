package com.liansishen.numen.api.block;

import java.util.Set;

import com.liansishen.numen.api.compat.BlockState17;

/**
 * “身体碰到这种方块会怎样”的回答者接口。
 */
@FunctionalInterface
public interface BlockTouch {

    Set<Touch> touches(BlockState17 state);
}
