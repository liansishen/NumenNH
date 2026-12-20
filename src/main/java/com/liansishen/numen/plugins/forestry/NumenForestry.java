package com.liansishen.numen.plugins.forestry;

import java.nio.file.Path;

import com.liansishen.numen.api.NumenPlugins;
import com.liansishen.numen.api.Questions;

/**
 * GTNH 1.7.10 ForestryMC 联动入口（命名空间 {@code forestry}，目标模组 {@code Forestry}）。
 */
public final class NumenForestry {

    static final String NAMESPACE = "forestry";

    private NumenForestry() {}

    public static void install() {
        install(null);
    }

    public static void install(Path content) {
        NumenPlugins.register(NAMESPACE, numen -> {
            if (content != null) {
                numen.bundleContent(content);
            }
            numen.guide(ForestryGuide.TEXT);
            numen.answer(Questions.ITEM, "forestry_item", ForestryDescribers.itemDescriber());
            numen.answer(Questions.BLOCK, "forestry_block", ForestryDescribers.blockDescriber());
            numen.api(ForestryApi.class);
        });
    }
}
