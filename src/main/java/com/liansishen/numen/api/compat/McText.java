package com.liansishen.numen.api.compat;

import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.StatCollector;

/**
 * 文本组件构造助手，替代 1.16+ {@code Component} 静态工厂方法。
 */
public final class McText {

    private McText() {}

    public static IChatComponent literal(String text) {
        return new ChatComponentText(text == null ? "" : text);
    }

    public static IChatComponent translatable(String key, Object... args) {
        return new ChatComponentTranslation(key, args);
    }

    public static IChatComponent translatableWithFallback(String key, String fallback, Object... args) {
        if (key != null && StatCollector.canTranslate(key)) {
            return new ChatComponentTranslation(key, args);
        }
        if (fallback == null) {
            return new ChatComponentText(key == null ? "" : key);
        }
        if (args == null || args.length == 0) {
            return new ChatComponentText(fallback);
        }
        try {
            return new ChatComponentText(String.format(fallback, args));
        } catch (RuntimeException ignored) {
            return new ChatComponentText(fallback);
        }
    }
}
