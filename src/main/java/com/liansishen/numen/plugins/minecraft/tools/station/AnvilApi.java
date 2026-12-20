package com.liansishen.numen.plugins.minecraft.tools.station;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.inventory.ContainerRepair;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.StackLabel;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Example;
import com.liansishen.numen.api.sdk.Fn;
import com.liansishen.numen.api.sdk.Note;
import com.liansishen.numen.api.sdk.Omitted;
import com.liansishen.numen.api.sdk.Pending;
import com.liansishen.numen.api.sdk.SeeAlso;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.sdk.StackRef;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Deed;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Move;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Step;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * 1.7.10 铁砧工具 API：槽位 0=主物品，1=辅物品，2=结果；改名调用 {@link ContainerRepair#updateItemName(String)}，
 * 费用读取 {@link ContainerRepair#maximumCost}。
 */
public final class AnvilApi {

    private static final String KIND = "anvil";
    private static final int INPUT_SLOT = 0;
    private static final int ADDITIONAL_SLOT = 1;
    private static final int RESULT_SLOT = 2;
    private static final int MAX_NAME_LENGTH = 40;
    private static final int[] ITEM = {INPUT_SLOT};
    private static final int[] OTHER = {ADDITIONAL_SLOT};
    private static final int[] RESULT = {RESULT_SLOT};

    private AnvilApi() {}

    public static void install(NumenApi numen) {
        numen.api(AnvilApi.class);
    }

    @Doc("What an anvil made.")
    public record AnvilWork(@Doc("The item as it is now.") Stations.Product item,
                            @Doc("Experience levels it cost.") int levels) {}

    public record Combine(@Doc("The anvil's cell.") BlockPos anvil,
                          @Doc("The item to work on, minecraft:diamond_pickaxe: one you carry.") StackRef item,
                          @Doc("What goes onto it: another of the same item, an enchanted book, or the material it is "
                              + "repaired with.") StackRef other,
                          @Doc("Also name the result.") @Omitted("keep its name") Optional<String> name,
                          @Doc("How many of other to put in: a repair with its material uses up one or more.")
                          @Omitted("one") Optional<Integer> count) {}

    @Fn("Combine an item you carry with another at an anvil: repair it, or move the other one's enchantments onto it.")
    @Example("minecraft.anvil_combine({x = 120, y = 64, z = -35}, \"minecraft:diamond_pickaxe\", \"minecraft:enchanted_book\")")
    @Example("minecraft.anvil_combine({x = 120, y = 64, z = -35}, \"minecraft:iron_pickaxe\", \"minecraft:iron_ingot\", "
        + "{count = 2, name = \"Digger\"})")
    @Note("Walks up to the anvil when it is out of reach, puts the two in, takes the result and anything left of "
        + "other back. The item and other taken are the first of each in your inventory; pass an entry of "
        + "minecraft.items() for either to name which one (the damaged pickaxe, the book with the enchantment "
        + "you want).")
    @Note("Returns the item as it is now and the experience levels it cost. When the two do not combine, or you "
        + "have fewer levels than it costs, it fails saying so, and what was put in comes back to you.")
    @SeeAlso("minecraft.anvil_rename")
    public static Pending<AnvilWork> anvilCombine(ServerCall call, Combine args) {
        Integer count = Stations.count("count", args.count());
        return work(call, args.anvil(), args.item().in(call.her().inventory),
            args.other().in(call.her().inventory), count == null ? 1 : count,
            args.name().orElse(null));
    }

    public record Rename(@Doc("The anvil's cell.") BlockPos anvil,
                         @Doc("The item to name, minecraft:iron_sword: one you carry.") StackRef item,
                         @Doc("Its new name, up to " + MAX_NAME_LENGTH + " characters.") String name) {}

    @Fn("Give an item you carry a name at an anvil.")
    @Example("minecraft.anvil_rename({x = 120, y = 64, z = -35}, \"minecraft:iron_sword\", \"Excalibur\")")
    @Note("Walks up to the anvil when it is out of reach, puts the item in, names it and takes it back.")
    @Note("Returns the item as it is now and the experience levels it cost. It fails, and the item comes back to "
        + "you, when you have fewer levels than it costs or the item already has that name.")
    @SeeAlso("minecraft.anvil_combine")
    public static Pending<AnvilWork> anvilRename(ServerCall call, Rename args) {
        return work(call, args.anvil(), args.item().in(call.her().inventory), null, 0,
            args.name());
    }

    private static Pending<AnvilWork> work(ServerCall call, BlockPos anvil, Stacks.Which item, Stacks.Which other,
                                           int count, String name) {
        if (name != null && (name.isBlank() || name.length() > MAX_NAME_LENGTH)) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "a name is 1 to " + MAX_NAME_LENGTH + " characters", null);
        }
        AtomicReference<AnvilWork> made = new AtomicReference<>();
        List<Step> steps = new ArrayList<>();
        steps.add(Move.put(item, 1, ITEM, "the item to work on"));
        if (other != null) {
            steps.add(Move.put(other, count, OTHER, "what goes onto it"));
        }
        steps.add(new Deed((menu, her) -> {
            ContainerRepair anvilMenu = (ContainerRepair) menu;
            if (name != null) {
                anvilMenu.updateItemName(name);
            }
            made.set(priced(anvilMenu, her, name, other != null));
            return name == null ? null : "named it \"" + name + "\"";
        }));
        steps.add(Move.take(null, null, RESULT, "the result", false));
        if (other != null && count > 1) {
            steps.add(Move.take(null, null, OTHER, null, true));
        }
        return Stations.at(call, anvil, ContainerRepair.class, KIND, steps, made::get);
    }

    private static AnvilWork priced(ContainerRepair menu, NumenPlayer her, String name, boolean combining) {
        ItemStack item = menu.getSlot(INPUT_SLOT).getStack();
        ItemStack result = menu.getSlot(RESULT_SLOT).getStack();
        int cost = menu.maximumCost;
        if (Stacks.isEmpty(result)) {
            String why = cost >= 40
                ? "the work would cost " + cost + " experience levels, which it refuses as too expensive"
                : combining
                    ? StackLabel.brief(her, item) + " and "
                        + StackLabel.brief(her, menu.getSlot(ADDITIONAL_SLOT).getStack()) + " do not combine"
                    : name != null && item != null && item.getDisplayName().equals(name)
                        ? "the item is already named \"" + name + "\""
                        : "it makes nothing of " + StackLabel.brief(her, item);
            throw new ApiError(ErrorKind.FAILED, "the anvil shows no result: " + why, null);
        }
        boolean free = her.capabilities.isCreativeMode;
        if (!free && her.experienceLevel < cost) {
            throw new ApiError(ErrorKind.FAILED, "the anvil asks " + cost + " experience levels for "
                + StackLabel.brief(her, result) + "; you have " + her.experienceLevel, null);
        }
        return new AnvilWork(Stations.product(her, result), free ? 0 : cost);
    }
}
