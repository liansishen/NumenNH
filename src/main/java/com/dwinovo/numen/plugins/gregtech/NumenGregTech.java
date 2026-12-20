package com.dwinovo.numen.plugins.gregtech;

import com.dwinovo.numen.api.NumenPlugins;
import com.dwinovo.numen.api.Questions;

/**
 * GTNH 1.7.10 GregTech 5 Unofficial 联动入口（命名空间 {@code gregtech}，目标模组 {@code gregtech}）。
 */
public final class NumenGregTech {

    static final String NAMESPACE = "gregtech";

    private NumenGregTech() {}

    public static void install() {
        NumenPlugins.register(NAMESPACE, numen -> {
            numen.guide(GregTechGuide.TEXT);
            numen.taskRunner(GregTechToolTaskRecord.class, GregTechToolTask::new);
            numen.answer(Questions.ITEM_DURABILITY, "gt_tool", GregTechDescribers::readToolDurability);
            numen.answer(Questions.ITEM, "gt_item", GregTechDescribers.itemDescriber());
            numen.answer(Questions.BLOCK, "gt_block", GregTechDescribers.blockDescriber());
            numen.api(GregTechApi.class);
        });
    }
}
