package com.liansishen.numen.api.sdk;

import java.util.Map;

import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.describe.Subject;
import com.liansishen.numen.api.entity.Stacks;

@Doc("One kind of item in your backpack: every stack with the same item, meta and NBT, counted together.")
public record StackInfo(@Doc("The item id, minecraft:cobblestone.") String item,
    @Doc("How many you carry of this kind, all its stacks together.") int count,
    @Flatten @Asked(Subject.ITEM) Map<String, Object> asked,
    @Doc("The mark of this kind. Pass this whole entry to use exactly this kind.") String kind) {

    public static StackInfo of(Stacks.Kind kind, Map<String, Object> asked) {
        return new StackInfo(McRegistries.itemId(kind.sample().getItem()), kind.count(), asked, Stacks.code(kind.sample()));
    }
}
