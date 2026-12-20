package com.liansishen.numen.plugins.minecraft.nav;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.plugins.minecraft.WorkProfile;
import com.liansishen.numen.plugins.minecraft.data.ModItemTagData;

/**
 * 1.7.10 寻路垫路料管理（无副手，无重力方块）。
 */
public final class ThrowawayBlocks {

    private ThrowawayBlocks() {}

    public static List<Item> factory() {
        return ModItemTagData.defaultThrowawayItems();
    }

    public static Optional<Block> next(EntityPlayerMP player, List<Item> list) {
        InventoryPlayer inventory = player.inventory;
        for (Item item : list) {
            if (item instanceof ItemBlock block && inventory.hasItem(item)) {
                return Optional.of(block.field_150939_a);
            }
        }
        if (WorkProfile.of(player).freeMaterials()) {
            for (Item item : list) {
                if (item instanceof ItemBlock block) {
                    return Optional.of(block.field_150939_a);
                }
            }
        }
        return Optional.empty();
    }

    public static String idOf(Item item) {
        return McRegistries.itemId(item);
    }

    public static String shortageAdvice(EntityPlayerMP player, List<Item> list) {
        InventoryPlayer inv = player.inventory;
        Map<String, Integer> spare = new LinkedHashMap<>();
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (!Stacks.isEmpty(stack) && stack.getItem() instanceof ItemBlock && !list.contains(stack.getItem())) {
                spare.merge(idOf(stack.getItem()), stack.stackSize, Integer::sum);
            }
        }
        String carrying = spare.entrySet().stream()
            .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
            .map(e -> e.getKey() + "x" + e.getValue())
            .reduce((a, b) -> a + ", " + b)
            .orElse("");
        String allowed = list.isEmpty() ? "none" : String.join(", ", list.stream().map(ThrowawayBlocks::idOf).toList());
        StringBuilder out = new StringBuilder(" I carry none of the blocks this walk may spend (").append(allowed)
            .append(").");
        if (carrying.isEmpty()) {
            return out.append(" Get some of those blocks first.").toString();
        }
        return out.append(" I do carry ").append(carrying)
            .append(", which a walk does not spend: get some of the blocks above.").toString();
    }
}
