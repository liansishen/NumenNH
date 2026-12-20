package com.liansishen.numen.api.task;

import java.util.Arrays;
import java.util.List;

import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.compat.McText;

/**
 * 一件活"在做什么"给主人看的那一句:语言键 + 现场的词。
 */
public record Activity(String key, List<String> args) {

    public static final String DEFAULT_KEY = "numen.activity.default";

    public Activity {
        args = List.copyOf(args);
    }

    public static Activity of(String key, Object... args) {
        return new Activity(key, Arrays.stream(args).map(String::valueOf).toList());
    }

    public IChatComponent text() {
        return McText.translatable(this.key, this.args.toArray());
    }
}
