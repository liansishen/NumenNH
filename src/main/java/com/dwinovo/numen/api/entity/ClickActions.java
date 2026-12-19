package com.dwinovo.numen.api.entity;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import com.dwinovo.numen.api.Questions;
import com.dwinovo.numen.api.compat.BlockHit;
import com.dwinovo.numen.api.permission.Action;

/**
 * 回答“手里拿着这一叠、右键按在方块的这一面上会对世界做什么动作”。
 */
@FunctionalInterface
public interface ClickActions {

    List<Action> actions(EntityPlayerMP body, BlockHit hit, ItemStack stack);

    static List<Action> of(EntityPlayerMP body, BlockHit hit, ItemStack stack) {
        List<Action> out = new ArrayList<>();
        Questions.CLICK.askAround(answerer -> {
            List<Action> said = answerer.actions(body, hit, stack);
            return said == null ? null : List.copyOf(said);
        }, (name, said) -> out.addAll(said));
        return out;
    }
}
