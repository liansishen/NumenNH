package com.liansishen.numen.api.client.agent;

import com.liansishen.numen.api.agent.tool.ToolLine;

/**
 * 工具名翻成当前语言的话,界面里说"她在用哪个工具"的唯一一处:对话里的工具条、头顶气泡都用它。
 * 约定键 {@code numen.tool.<工具名>};没有译文的(MCP 外部工具)原样显示。
 */
public final class ToolWords {

    private ToolWords() {}

    public static String label(String name) {
        String key = ToolLine.key(name);
        return com.liansishen.numen.api.compat.client.ClientMc.hasTranslation(key) ? com.liansishen.numen.api.compat.client.ClientMc.i18n(key) : name;
    }
}
