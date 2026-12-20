package com.liansishen.numen.plugins.minecraft.act;

import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemBucket;
import net.minecraft.item.ItemFireball;
import net.minecraft.item.ItemFlintAndSteel;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.compat.BlockHit;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.entity.Mouse;
import com.liansishen.numen.api.entity.Replaceable;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.permission.Action;

/**
 * 1.7.10 右键方块意图回答者：方块物品、桶、打火石、火焰弹。
 */
public final class VanillaClicks {

    private VanillaClicks() {}

    public static void install(NumenApi numen) {
        numen.answer(Questions.CLICK, "block_item", (body, hit, stack) ->
            !Stacks.isEmpty(stack) && stack.getItem() instanceof ItemBlock block
                ? placing(body, Replaceable.landing(body.getServerForPlayer(), hit.pos(), hit.face(), block.field_150939_a),
                    stack)
                : List.of());
        numen.answer(Questions.CLICK, "bucket", (body, hit, stack) ->
            !Stacks.isEmpty(stack) && stack.getItem() instanceof ItemBucket
                ? placing(body, bucketTarget(body, stack), stack)
                : List.of());
        numen.answer(Questions.CLICK, "flint_and_steel", (body, hit, stack) ->
            !Stacks.isEmpty(stack) && stack.getItem() instanceof ItemFlintAndSteel
                ? placing(body, front(hit), stack)
                : List.of());
        numen.answer(Questions.CLICK, "fire_charge", (body, hit, stack) ->
            !Stacks.isEmpty(stack) && stack.getItem() instanceof ItemFireball
                ? placing(body, front(hit), stack)
                : List.of());
    }

    private static BlockPos front(BlockHit hit) {
        return hit.pos().relative(hit.face());
    }

    private static BlockPos bucketTarget(EntityPlayerMP body, ItemStack stack) {
        boolean empty = stack.getItem() == Items.bucket;
        BlockHit ray = Mouse.itemRay(body, empty);
        if (ray == null) {
            return null;
        }
        return empty ? ray.pos() : front(ray);
    }

    private static List<Action> placing(EntityPlayerMP body, BlockPos at, ItemStack stack) {
        return at == null ? List.of()
            : List.of(Action.place(at, BlockState17.of(body.getServerForPlayer(), at), stack.getItem()));
    }
}
