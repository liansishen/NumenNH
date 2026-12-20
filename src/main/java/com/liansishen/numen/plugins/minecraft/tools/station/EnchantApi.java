package com.liansishen.numen.plugins.minecraft.tools.station;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.inventory.ContainerEnchantment;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.StackLabel;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Call;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Example;
import com.liansishen.numen.api.sdk.Fn;
import com.liansishen.numen.api.sdk.Note;
import com.liansishen.numen.api.sdk.Pending;
import com.liansishen.numen.api.sdk.SeeAlso;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.sdk.StackRef;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Deed;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Move;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * 1.7.10 附魔台工具（单槽位，无需青金石，直接消耗经验等级）。
 */
public final class EnchantApi {

    private static final String KIND = "enchanting table";
    private static final int[] ITEM = { 0 };

    private EnchantApi() {}

    public static void install(NumenApi numen) {
        numen.api(EnchantApi.class);
    }

    public record EnchantChoice(
        int option,
        int levels,
        boolean offered,
        Optional<String> enchantment,
        Optional<Integer> enchantmentLevel) {}

    public record EnchantOptions(List<EnchantChoice> options, int levels) {}

    public record Look(@Doc("The enchanting table's cell.") BlockPos enchantingTable, @Doc("The item to enchant.") StackRef item) {}

    @Fn("What an enchanting table offers for an item you carry: its three options and your levels.")
    @Example("minecraft.enchant_options({x = 120, y = 64, z = -35}, \"minecraft:diamond_sword\")")
    @SeeAlso("minecraft.enchant")
    public static Pending<EnchantOptions> enchantOptions(ServerCall call, Look args) {
        AtomicReference<EnchantOptions> read = new AtomicReference<>();
        return Stations.at(
            call,
            args.enchantingTable(),
            ContainerEnchantment.class,
            KIND,
            List.of(
                Move.put(args.item().in(call.her().inventory), 1, ITEM, "the item to enchant"),
                new Deed((menu, her) -> {
                    read.set(read((ContainerEnchantment) menu, her));
                    return null;
                }),
                Move.take(null, null, ITEM, null, false)),
            read::get);
    }

    public record Apply(
        @Doc("The enchanting table's cell.") BlockPos enchantingTable,
        @Doc("The item to enchant.") StackRef item,
        @Doc("Which option, 1 to 3.") int option) {}

    @Fn("Enchant an item you carry at an enchanting table with one of its three options.")
    @Note("On 1.7.10, enchanting does not require lapis lazuli.")
    @SeeAlso("minecraft.enchant_options")
    public static Pending<Stations.Product> enchant(ServerCall call, Apply args) {
        int n = args.option();
        String options = Call.of("minecraft.enchant_options", args.enchantingTable(), args.item());
        if (n < 1 || n > 3) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "an enchanting table has options 1 to 3; " + n + " is not one", options);
        }
        Stacks.Which item = args.item().in(call.her().inventory);
        AtomicReference<Stations.Product> made = new AtomicReference<>();
        return Stations.at(
            call,
            args.enchantingTable(),
            ContainerEnchantment.class,
            KIND,
            List.of(
                Move.put(item, 1, ITEM, "the item to enchant"),
                new Deed((menu, her) -> {
                    ItemStack now = press((ContainerEnchantment) menu, her, n, options);
                    made.set(Stations.product(her, now));
                    return "option " + n + " made it " + StackLabel.brief(now, made.get().asked());
                }),
                Move.take(null, null, ITEM, null, false)),
            made::get);
    }

    private static EnchantOptions read(ContainerEnchantment menu, NumenPlayer her) {
        List<EnchantChoice> options = new ArrayList<>();
        for (int i = 0; i < menu.enchantLevels.length; i++) {
            int cost = menu.enchantLevels[i];
            options.add(new EnchantChoice(i + 1, cost, cost > 0, Optional.empty(), Optional.empty()));
        }
        return new EnchantOptions(options, her.experienceLevel);
    }

    private static ItemStack press(ContainerEnchantment menu, NumenPlayer her, int n, String options) {
        ItemStack before = menu.getSlot(ITEM[0]).getStack();
        ItemStack snap = before == null ? null : before.copy();
        menu.enchantItem(her, n - 1);
        ItemStack now = menu.getSlot(ITEM[0]).getStack();
        if (ItemStack.areItemStacksEqual(snap, now)) {
            int cost = menu.enchantLevels[n - 1];
            if (cost <= 0) {
                throw new ApiError(ErrorKind.FAILED, "nothing was enchanted: option " + n + " is not offered", options);
            }
            throw new ApiError(
                ErrorKind.FAILED,
                "nothing was enchanted: option " + n + " asks for " + cost + " levels; you have " + her.experienceLevel,
                null);
        }
        return now.copy();
    }
}
