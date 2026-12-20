package com.liansishen.numen.api.client.ui.mc;

import java.util.function.BiFunction;
import java.util.function.Consumer;

import com.liansishen.numen.api.client.ui.widget.TextInput;

/**
 * 1.7.10 文本输入适配器：保留与上游一致的 {@link #mountVia} / {@link #factory} 签名，
 * 默认返回 {@code null}，让 {@code core/ui} 自动使用内置纯内存输入引擎（支持中文、选区、光标与剪贴板），
 * 避免与 1.7.10 {@code GuiScreen} 产生 Mixin 冲突。
 */
public final class McTextInput {

    private McTextInput() {}

    public static void mountVia(Consumer<Object> m, Consumer<Object> f) {
        // 纯内存输入模式，无需挂载原版控件
    }

    public static BiFunction<String, Consumer<String>, TextInput> factory() {
        return (initial, onChange) -> null;
    }
}
