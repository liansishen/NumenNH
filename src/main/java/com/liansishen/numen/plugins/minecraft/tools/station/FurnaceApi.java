package com.liansishen.numen.plugins.minecraft.tools.station;

import java.util.List;
import java.util.Optional;

import net.minecraft.inventory.ContainerFurnace;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Example;
import com.liansishen.numen.api.sdk.Fn;
import com.liansishen.numen.api.sdk.Omitted;
import com.liansishen.numen.api.sdk.Pending;
import com.liansishen.numen.api.sdk.Positional;
import com.liansishen.numen.api.sdk.SeeAlso;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.sdk.StackRef;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Move;

/**
 * 1.7.10 熔炉工具（槽位 0=原料，1=燃料，2=产出）。
 */
public final class FurnaceApi {

    private static final String KIND = "furnace";
    private static final int[] INPUT = { 0 };
    private static final int[] FUEL = { 1 };
    private static final int[] OUTPUT = { 2 };

    private FurnaceApi() {}

    public static void install(NumenApi numen) {
        numen.api(FurnaceApi.class);
    }

    public record Load(
        @Doc("The furnace's cell.") BlockPos furnace,
        @Doc("The item.") StackRef item,
        @Doc("How many.") @Omitted("all you carry of it") @Positional Optional<Integer> count) {}

    @Fn("Put items into a furnace's input slot, to be cooked.")
    @Example("minecraft.furnace_input({x = 120, y = 64, z = -35}, \"minecraft:iron_ore\", 8)")
    @SeeAlso({ "minecraft.furnace_fuel", "minecraft.furnace_take", "minecraft.block" })
    public static Pending<Integer> furnaceInput(ServerCall call, Load args) {
        return load(call, args, INPUT, "input");
    }

    @Fn("Put items into a furnace's fuel slot.")
    @Example("minecraft.furnace_fuel({x = 120, y = 64, z = -35}, \"minecraft:coal\", 1)")
    @SeeAlso({ "minecraft.furnace_input", "minecraft.furnace_take" })
    public static Pending<Integer> furnaceFuel(ServerCall call, Load args) {
        return load(call, args, FUEL, "fuel");
    }

    private static Pending<Integer> load(ServerCall call, Load args, int[] slots, String role) {
        Move put = Move.put(args.item().in(call.her().inventory), args.count().orElse(null), slots, role);
        return Stations.at(call, args.furnace(), ContainerFurnace.class, KIND, List.of(put), () -> put.moved().count());
    }

    public record Furnace(@Doc("The furnace's cell.") BlockPos furnace) {}

    @Fn("Take everything that is cooked out of a furnace's output slot.")
    @SeeAlso({ "minecraft.furnace_input", "minecraft.block" })
    public static Pending<List<Stations.Taken>> furnaceTake(ServerCall call, Furnace args) {
        Move take = Move.take(null, null, OUTPUT, "the output", true);
        return Stations.at(
            call,
            args.furnace(),
            ContainerFurnace.class,
            KIND,
            List.of(take),
            () -> Stations.taken(take.moved()));
    }
}
