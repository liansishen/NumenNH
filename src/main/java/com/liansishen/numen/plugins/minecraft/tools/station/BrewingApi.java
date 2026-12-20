package com.liansishen.numen.plugins.minecraft.tools.station;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.init.Items;
import net.minecraft.inventory.ContainerBrewingStand;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Example;
import com.liansishen.numen.api.sdk.Fn;
import com.liansishen.numen.api.sdk.Note;
import com.liansishen.numen.api.sdk.Omitted;
import com.liansishen.numen.api.sdk.Pending;
import com.liansishen.numen.api.sdk.Positional;
import com.liansishen.numen.api.sdk.SeeAlso;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.sdk.StackRef;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Move;

/**
 * 1.7.10 酿造台工具（槽位 0..2=瓶子，3=材料；1.7.10 无需烈焰粉燃料）。
 */
public final class BrewingApi {

    private static final String KIND = "brewing stand";
    private static final int[] BOTTLES = { 0, 1, 2 };
    private static final int[] INGREDIENT = { 3 };

    private BrewingApi() {}

    public static void install(NumenApi numen) {
        numen.api(BrewingApi.class);
    }

    public record Load(
        @Doc("The brewing stand's cell.") BlockPos stand,
        @Doc("The item.") StackRef item,
        @Doc("How many.") @Omitted("all you carry of it that fit") @Positional Optional<Integer> count) {}

    @Fn("Put bottles into a brewing stand's three bottle slots, one bottle a slot.")
    @Example("minecraft.brewing_bottles({x = 120, y = 64, z = -35}, \"minecraft:potion\")")
    @SeeAlso({ "minecraft.brewing_ingredient", "minecraft.brewing_take" })
    public static Pending<Integer> brewingBottles(ServerCall call, Load args) {
        return load(call, args.stand(), args.item().in(call.her().inventory), args.count(), BOTTLES, "bottles");
    }

    @Fn("Put items into a brewing stand's ingredient slot.")
    @Example("minecraft.brewing_ingredient({x = 120, y = 64, z = -35}, \"minecraft:nether_wart\", 1)")
    @SeeAlso({ "minecraft.brewing_bottles", "minecraft.block" })
    public static Pending<Integer> brewingIngredient(ServerCall call, Load args) {
        return load(call, args.stand(), args.item().in(call.her().inventory), args.count(), INGREDIENT, "the ingredient");
    }

    private static Pending<Integer> load(ServerCall call, BlockPos stand, Stacks.Which item, Optional<Integer> count,
        int[] slots, String role) {
        Move put = Move.put(item, Stations.count("count", count), slots, role);
        return Stations.at(call, stand, ContainerBrewingStand.class, KIND, List.of(put), () -> put.moved().count());
    }

    public record Stand(@Doc("The brewing stand's cell.") BlockPos stand) {}

    @Fn("Take every bottle out of a brewing stand's three bottle slots.")
    @Note("On 1.7.10, brewing stands do not require blaze powder fuel.")
    @SeeAlso({ "minecraft.brewing_bottles", "minecraft.brewing_ingredient" })
    public static Pending<List<Stations.Taken>> brewingTake(ServerCall call, Stand args) {
        Move take = Move.take(null, null, BOTTLES, "the bottles", true);
        return Stations.at(
            call,
            args.stand(),
            ContainerBrewingStand.class,
            KIND,
            List.of(take),
            () -> Stations.taken(take.moved()));
    }
}
