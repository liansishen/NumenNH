package com.liansishen.numen.api;

import java.util.Set;

import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.block.BlockTouch;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.describe.Describer;
import com.liansishen.numen.api.describe.ItemDurability;
import com.liansishen.numen.api.entity.ClickActions;
import com.liansishen.numen.api.permission.Answerer;
import com.liansishen.numen.api.permission.BlockOwner;
import com.liansishen.numen.api.permission.EntityOwner;
import com.liansishen.numen.api.permission.Ownership;
import com.liansishen.numen.api.sdk.EntityName;

/**
 * Numen API 内置的全部扩展问题常量。
 */
public final class Questions {

    private Questions() {}

    public static final Question<Describer<BlockPos>> BLOCK = Question
        .of("block", Set.of("name", "pos", "distance"), Describer::names);

    public static final Question<Describer<Entity>> ENTITY = Question
        .of("entity", Set.of("id", "type", "pos", "name", "category", "distance", "owner"), Describer::names);

    public static final Question<Describer<ItemStack>> ITEM = Question
        .of("item", Set.of("item", "count", "kind"), Describer::names);

    public static final Question<ItemDurability> ITEM_DURABILITY = Question.of("item_durability");

    public static final Question<ClickActions> CLICK = Question.of("click");

    public static final Question<Answerer> PERMIT = Question.of("permit");

    static {
        PERMIT.register(Ownership.NAME, new Ownership());
    }

    public static final Question<EntityOwner> ENTITY_OWNER = Question.of("entity_owner");

    public static final Question<BlockOwner> BLOCK_OWNER = Question.of("block_owner");

    public static final Question<EntityName> ENTITY_NAME = Question.of("entity_name");

    public static final Question<BlockTouch> BLOCK_TOUCH = Question.of("block_touch");
}
