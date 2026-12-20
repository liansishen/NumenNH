package com.liansishen.numen.api.block;

import java.util.EnumSet;
import java.util.Set;

import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.compat.BlockState17;

/**
 * 汇总登记在 {@link Questions#BLOCK_TOUCH} 下的全部方块触碰事实。
 */
public final class Touches {

    private Touches() {}

    public static Set<Touch> of(BlockState17 state) {
        EnumSet<Touch> said = EnumSet.noneOf(Touch.class);
        Questions.BLOCK_TOUCH.askAround(answerer -> answerer.touches(state), (name, touches) -> said.addAll(touches));
        return said;
    }

    public static long revision() {
        return Questions.BLOCK_TOUCH.revision();
    }
}
