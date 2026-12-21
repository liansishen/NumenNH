package com.liansishen.numen.plugins.tconstruct;

import java.nio.file.Path;

import com.liansishen.numen.api.NumenPlugins;
import com.liansishen.numen.api.Questions;

/**
 * GTNH 1.7.10 匠魂（Tinkers' Construct）联动入口（命名空间 {@code tconstruct}，目标模组 {@code TConstruct}）。
 */
public final class NumenTConstruct {

    static final String NAMESPACE = "tconstruct";

    private NumenTConstruct() {}

    public static void install() {
        install(null);
    }

    public static void install(Path content) {
        NumenPlugins.register(NAMESPACE, numen -> {
            if (content != null) {
                numen.bundleContent(content);
            }
            numen.guide(TConstructGuide.TEXT);
            numen.taskRunner(TConstructActionTaskRecord.class, TConstructActionTask::new);
            numen.answer(Questions.ITEM_DURABILITY, "tconstruct_tool", TConstructDescribers::readDurability);
            numen.answer(Questions.ITEM, "tconstruct_tool", TConstructDescribers.toolDescriber());
            numen.answer(Questions.BLOCK, "tconstruct_smeltery", TConstructDescribers.smelteryDescriber());
            numen.api(TConstructApi.class);
        });
    }
}
