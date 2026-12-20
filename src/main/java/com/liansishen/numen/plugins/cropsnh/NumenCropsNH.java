package com.liansishen.numen.plugins.cropsnh;

import java.nio.file.Path;

import com.liansishen.numen.api.NumenPlugins;
import com.liansishen.numen.api.Questions;

/**
 * GTNH 1.7.10 CropsNH 联动入口（命名空间 {@code cropsnh}，目标模组 {@code cropsnh}）。
 */
public final class NumenCropsNH {

    static final String NAMESPACE = "cropsnh";

    private NumenCropsNH() {}

    public static void install() {
        install(null);
    }

    public static void install(Path content) {
        NumenPlugins.register(NAMESPACE, numen -> {
            if (content != null) {
                numen.bundleContent(content);
            }
            numen.guide(CropsNHGuide.TEXT);
            numen.taskRunner(CropsNHActionTaskRecord.class, CropsNHActionTask::new);
            numen.answer(Questions.ITEM, "cropsnh_item", CropsNHDescribers.itemDescriber());
            numen.answer(Questions.BLOCK, "cropsnh_block", CropsNHDescribers.blockDescriber());
            numen.api(CropsNHApi.class);
        });
    }
}
