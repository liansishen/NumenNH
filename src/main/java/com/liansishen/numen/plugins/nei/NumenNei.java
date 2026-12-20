package com.liansishen.numen.plugins.nei;

import java.nio.file.Path;

import com.liansishen.numen.api.NumenPlugins;

/**
 * GTNH 1.7.10 NEI 联动入口（命名空间 {@code nei}，目标模组 {@code NotEnoughItems}）。
 * 本类不引用任何 {@code codechicken.nei.*} 或客户端类；实际查询隔离在 {@link NeiLookups}。
 */
public final class NumenNei {

    static final String NAMESPACE = "nei";
    static final String TARGET_MOD = "NotEnoughItems";

    private NumenNei() {}

    public static void install() {
        install(null);
    }

    /** 由 {@code Gate#openClientMod} 放行后调用，两侧无条件登记。 */
    public static void install(Path content) {
        NumenPlugins.registerForClientMod(NAMESPACE, TARGET_MOD, numen -> {
            if (content != null) {
                numen.bundleContent(content);
            }
            numen.guide(NeiGuide.TEXT);
            numen.api(NeiApi.class);
        });
    }
}
