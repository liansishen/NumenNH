package com.dwinovo.numen.plugins.tconstruct;

import com.dwinovo.numen.api.NumenPlugins;
import com.dwinovo.numen.api.Questions;

/**
 * GTNH 1.7.10 匠魂（Tinkers' Construct）联动入口（命名空间 {@code tconstruct}，目标模组 {@code TConstruct}）。
 */
public final class NumenTConstruct {

    static final String NAMESPACE = "tconstruct";

    private NumenTConstruct() {}

    public static void install() {
        NumenPlugins.register(NAMESPACE, numen -> {
            numen.guide(TConstructGuide.TEXT);
            numen.answer(Questions.ITEM_DURABILITY, "tconstruct_tool", TConstructDescribers::readDurability);
            numen.answer(Questions.ITEM, "tconstruct_tool", TConstructDescribers.toolDescriber());
            numen.answer(Questions.BLOCK, "tconstruct_smeltery", TConstructDescribers.smelteryDescriber());
            numen.api(TConstructApi.class);
        });
    }
}
