package com.liansishen.numen.api.gear;

import java.util.List;
import java.util.Set;

import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 一处能把东西穿戴在身上的来源（原版护甲、Baubles 等）。
 */
public interface GearSource {

    List<GearSlot> slots(NumenPlayer body);

    Set<String> kindsOf(NumenPlayer body, ItemStack stack);
}
