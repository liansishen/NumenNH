package com.liansishen.numen.plugins.thaumcraft;

import java.nio.file.Path;

import com.liansishen.numen.api.NumenPlugins;
import com.liansishen.numen.api.Questions;

/**
 * GTNH 1.7.10 神秘时代（Thaumcraft 4）联动入口（命名空间 {@code thaumcraft}，目标模组 {@code Thaumcraft}）。
 */
public final class NumenThaumcraft {

    static final String NAMESPACE = "thaumcraft";

    private NumenThaumcraft() {}

    public static void install() {
        install(null);
    }

    public static void install(Path content) {
        NumenPlugins.register(NAMESPACE, numen -> {
            if (content != null) {
                numen.bundleContent(content);
            }
            numen.guide(ThaumcraftGuide.TEXT);
            numen.taskRunner(ThaumcraftActionTaskRecord.class, ThaumcraftActionTask::new);
            numen.taskRunner(ThaumcraftPhase2TaskRecord.class, ThaumcraftPhase2Task::new);
            numen.answer(Questions.ITEM, "thaumcraft_item", ThaumcraftDescribers.itemDescriber());
            numen.answer(Questions.BLOCK, "thaumcraft_block", ThaumcraftDescribers.blockDescriber());
            numen.api(NumenThaumcraftApi.class);
            numen.api(NumenThaumcraftPhase2Api.class);
        });
    }
}
