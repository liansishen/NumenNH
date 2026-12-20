package com.liansishen.numen.plugins.minecraft.tools.station;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.sdk.CellOrEntity;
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
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

import java.util.List;
import java.util.Optional;

/**
 * 往原版那些只管装东西的东西里放、从里面取——箱子、木桶、漏斗、投掷器、发射器、潜影盒、箱子矿车。放进哪一格
 * 由它自己的界面分(和按住 Shift 点一样);要说清放进哪一格的(熔炉的燃料)有自己的一组。
 */
public final class ContainerApi {

    private static final String KIND = "container";

    private ContainerApi() {}

    public static void install(NumenApi numen) {
        numen.api(ContainerApi.class);
    }

    /** 往哪儿放、放什么、放几件、可选指定底层槽位号。 */
    public record Put(@Doc("The container: its cell (a Pos, a Block), or an entity that opens one when right-clicked (a "
            + "chest minecart).") CellOrEntity target,
                      @Doc("The item, e.g. minecraft:cobblestone or gregtech:gt.metaitem.01:32301.") StackRef item,
                      @Doc("How many.") @Omitted("all you carry of it") @Positional Optional<Integer> count,
                      @Doc("Specific underlying inventory slot index (matching gregtech.machine().slots[i].slot).")
                      @Omitted("use container shift-click priority") Optional<Integer> slot) {}

    @Fn("Put items of one kind from your inventory into a container: all of them, or count.")
    @Example("minecraft.put({x = 120, y = 64, z = -35}, \"minecraft:cobblestone\")")
    @Example("minecraft.put(chest, \"minecraft:coal\", 8)")
    @Example("minecraft.put(machine, \"gregtech:gt.metaitem.01:32301\", 1, {slot = 3})")
    @Note("Walks up to it when it is out of reach, opens it, puts the items in and closes it; the walk is told in the "
            + "result. On ModularUI machines, omitting slot follows shift-click priority and skips special/charger/phantom slots.")
    @Note("Naming only the item puts in every stack of it. To put in one kind of it only (the empty shulker boxes, not "
            + "the full one), pass that kind's entry of minecraft.items() as item.")
    @Note("Returns how many went in; fewer than asked when it ran out of room. None at all fails: no_material when you "
            + "carry none, failed when there is no room.")
    @Note("What it holds is read with minecraft.block, without opening it.")
    @SeeAlso({"minecraft.take", "minecraft.block"})
    public static Pending<Integer> put(ServerCall call, Put args) {
        Move put;
        if (args.slot().isPresent()) {
            int s = args.slot().get();
            if (s < 0) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "slot must be >= 0; got " + s, null);
            }
            put = Move.putSlots(args.item().in(call.her().inventory), args.count().orElse(null), new int[]{ s }, "slot " + s);
        } else {
            put = Move.put(args.item().in(call.her().inventory), args.count().orElse(null), null, null);
        }
        return Stations.at(call, args.target(), null, KIND, List.of(put), () -> put.moved().count());
    }

    /** 从哪儿取、取什么、取几件、可选指定底层槽位号。 */
    public record Take(@Doc("The container: its cell (a Pos, a Block), or an entity that opens one when right-clicked.")
                       CellOrEntity target,
                       @Doc("The item, e.g. minecraft:iron_ingot or gregtech:gt.metaitem.01:2035.") StackRef item,
                       @Doc("How many.") @Omitted("all it holds of it") @Positional Optional<Integer> count,
                       @Doc("Specific underlying inventory slot index to take from.")
                       @Omitted("search all container slots") Optional<Integer> slot) {}

    @Fn("Take items of one kind out of a container into your inventory: all of them, or count.")
    @Example("minecraft.take({x = 120, y = 64, z = -35}, \"minecraft:iron_ingot\")")
    @Example("minecraft.take(chest, \"minecraft:bread\", 3)")
    @Example("minecraft.take(machine, \"gregtech:gt.metaitem.01:2035\", 4, {slot = 6})")
    @Note("Walks up to it when it is out of reach, opens it, takes the items and closes it; the walk is told in the "
            + "result. Accepts mod:item:meta or mod:item@meta to distinguish metadata variants.")
    @Note("Returns how many came out; fewer than asked when it held no more or your inventory filled up. None at all "
            + "fails: not_found when it holds none.")
    @Note("Opening a container that holds things may ask your owner first when it is neither yours nor your "
            + "owner's; the call waits for the answer. Once it is open, taking out is not asked again.")
    @SeeAlso({"minecraft.put", "minecraft.block"})
    public static Pending<Integer> take(ServerCall call, Take args) {
        Move take;
        if (args.slot().isPresent()) {
            int s = args.slot().get();
            if (s < 0) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT, "slot must be >= 0; got " + s, null);
            }
            take = Move.takeSlots(args.item().toWhich(), args.count().orElse(null), new int[]{ s }, "slot " + s, false);
        } else {
            take = Move.takeSlots(args.item().toWhich(), args.count().orElse(null), null, null, false);
        }
        return Stations.at(call, args.target(), null, KIND, List.of(take), () -> take.moved().count());
    }
}
