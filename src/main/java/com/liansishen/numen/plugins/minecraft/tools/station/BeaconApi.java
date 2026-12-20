package com.liansishen.numen.plugins.minecraft.tools.station;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.inventory.ContainerBeacon;
import net.minecraft.potion.Potion;
import net.minecraft.tileentity.TileEntityBeacon;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.compat.BlockPos;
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
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Deed;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Move;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * 1.7.10 信标工具 API：通过 {@link ContainerBeacon#func_148327_e()} 访问 {@link TileEntityBeacon}，
 * 校验金字塔层数、放入付款物品后直接设置主/副药水效果并扣除 1 个付款物品。
 */
public final class BeaconApi {

    private static final String KIND = "beacon";
    private static final int[] PAYMENT = {0};

    private BeaconApi() {}

    public static void install(NumenApi numen) {
        numen.api(BeaconApi.class);
    }

    @Doc("What a beacon is set to.")
    public record BeaconPowers(@Doc("Its primary effect, haste.") String primary,
                               @Doc("Its secondary effect, when it has one.") Optional<String> secondary,
                               @Doc("The pyramid levels under it, 1 to 4.") int levels) {}

    public record Set(@Doc("The beacon's cell.") BlockPos beacon,
                      @Doc("The item to pay with, minecraft:iron_ingot: one of them is used up.") StackRef pay,
                      @Doc("The primary effect by name, haste.") String primary,
                      @Doc("The secondary effect by name: regeneration, or the primary again.")
                      @Omitted("set no secondary effect") @Positional Optional<String> secondary) {}

    @Fn("Set the effect a beacon gives, paying one item you carry.")
    @Example("minecraft.beacon_set({x = 120, y = 64, z = -35}, \"minecraft:iron_ingot\", \"haste\")")
    @Example("minecraft.beacon_set({x = 120, y = 64, z = -35}, \"minecraft:emerald\", \"strength\", \"regeneration\")")
    @Note("Walks up to the beacon when it is out of reach, checks its pyramid allows the effects, puts the payment "
        + "in and sets them.")
    @Note("Returns what the beacon is set to. When its pyramid does not allow an effect it fails before paying, "
        + "saying how many levels it has and which effects those allow.")
    @SeeAlso("minecraft.block")
    public static Pending<BeaconPowers> beaconSet(ServerCall call, Set args) {
        Potion primary = named(args.primary(), BeaconEffects.primaries(BeaconEffects.SECONDARY_LEVELS), "primary");
        Potion secondary = args.secondary().isEmpty() ? null
            : named(args.secondary().get(), secondaries(BeaconEffects.SECONDARY_LEVELS, primary), "secondary");
        AtomicReference<BeaconPowers> set = new AtomicReference<>();
        return Stations.at(call, args.beacon(), ContainerBeacon.class, KIND, List.of(
            new Deed((menu, her) -> {
                TileEntityBeacon te = ((ContainerBeacon) menu).func_148327_e();
                allowed(te, primary, secondary);
                return null;
            }),
            Move.put(args.pay().in(call.her().inventory), 1, PAYMENT, "payment"),
            new Deed((menu, her) -> {
                ContainerBeacon cb = (ContainerBeacon) menu;
                TileEntityBeacon te = cb.func_148327_e();
                if (te.getStackInSlot(0) == null) {
                    throw new ApiError(ErrorKind.FAILED, "the beacon has no payment item", null);
                }
                te.setPrimaryEffect(primary.id);
                te.setSecondaryEffect(secondary == null ? 0 : secondary.id);
                te.decrStackSize(0, 1);
                te.markDirty();
                if (te.getPrimaryEffect() != primary.id
                    || (secondary != null && te.getSecondaryEffect() != secondary.id)) {
                    throw new ApiError(ErrorKind.FAILED, "the beacon kept its effects", null);
                }
                set.set(new BeaconPowers(
                    BeaconEffects.name(primary),
                    Optional.ofNullable(secondary).map(BeaconEffects::name),
                    te.getLevels()));
                return "set it to " + BeaconEffects.name(primary)
                    + (secondary == null ? "" : " with " + BeaconEffects.name(secondary));
            })), set::get);
    }

    private static void allowed(TileEntityBeacon te, Potion primary, Potion secondary) {
        int levels = te.getLevels();
        if (levels <= 0) {
            throw new ApiError(ErrorKind.FAILED, "this beacon has no pyramid under it (0 levels), so it gives no effect",
                null);
        }
        if (!BeaconEffects.primaries(levels).contains(primary)) {
            throw new ApiError(ErrorKind.FAILED, "this beacon has " + levels + " pyramid levels, which do not allow "
                + BeaconEffects.name(primary) + " as its primary effect; they allow "
                + String.join(", ", BeaconEffects.names(BeaconEffects.primaries(levels))),
                null);
        }
        if (secondary != null && !secondaries(levels, primary).contains(secondary)) {
            throw new ApiError(ErrorKind.FAILED, "this beacon has " + levels + " pyramid levels; a secondary effect "
                + "takes " + BeaconEffects.SECONDARY_LEVELS, null);
        }
    }

    private static Potion named(String name, List<Potion> among, String which) {
        String wanted = name.startsWith("minecraft:") ? name.substring("minecraft:".length()) : name;
        for (Potion each : among) {
            if (BeaconEffects.name(each).equals(wanted)) {
                return each;
            }
        }
        throw new ApiError(ErrorKind.BAD_ARGUMENT, name + " is not a beacon's " + which + " effect; those are "
            + String.join(", ", BeaconEffects.names(among)), null);
    }

    private static List<Potion> secondaries(int levels, Potion primary) {
        List<Potion> out = new ArrayList<>(BeaconEffects.secondaries(levels));
        if (levels >= BeaconEffects.SECONDARY_LEVELS) {
            out.add(primary);
        }
        return out;
    }
}
