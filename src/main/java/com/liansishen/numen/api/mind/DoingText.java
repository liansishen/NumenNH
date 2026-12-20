package com.liansishen.numen.api.mind;

import java.util.function.Predicate;

import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.agent.loop.LoopStatus;
import com.liansishen.numen.api.agent.tool.ToolLine;
import com.liansishen.numen.api.compat.McText;

/**
 * "她此刻在干什么"（{@link LoopStatus.Doing}）说成话的唯一一处。
 */
public final class DoingText {

    private DoingText() {}

    public static IChatComponent of(LoopStatus.Doing doing, Predicate<String> translated) {
        IChatComponent said = translated.test(doing.key())
            ? McText.translatable(doing.key(), doing.args().toArray())
            : McText.literal(doing.args().isEmpty() ? doing.key() : doing.args().get(0));
        return doing.key().startsWith(ToolLine.KEY_PREFIX) && doing.args().size() > 1
            ? ToolLine.of(said, doing.args().get(1))
            : said;
    }
}
