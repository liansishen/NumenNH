package com.liansishen.numen.api.agent.tool;

import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.compat.McText;

/**
 * 一次工具调用在主人面前怎么读：工具的名字，后面跟这个工具说这次调用读作什么（{@link NumenTool#summary}），
 * 没有可说的就只有名字。名字的译文约定键是 {@code numen.tool.<工具名>}。
 */
public final class ToolLine {

    public static final String KEY_PREFIX = "numen.tool.";

    private static final String SEPARATOR = "  ";

    private ToolLine() {}

    public static String key(String tool) {
        return KEY_PREFIX + tool;
    }

    public static String of(String label, String summary) {
        return summary.isEmpty() ? label : label + SEPARATOR + summary;
    }

    public static IChatComponent of(IChatComponent label, String summary) {
        return summary.isEmpty() ? label
            : McText.literal("").appendSibling(label.createCopy()).appendText(SEPARATOR + summary);
    }
}
