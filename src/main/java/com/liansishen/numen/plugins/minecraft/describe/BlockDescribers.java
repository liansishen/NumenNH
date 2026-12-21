package com.liansishen.numen.plugins.minecraft.describe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.tileentity.TileEntityFurnace;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.describe.Describer;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.platform.Services;
import com.liansishen.numen.api.platform.services.BlockStorageReading;
import com.liansishen.numen.api.sdk.Countdown;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.plugins.minecraft.Constants;

/**
 * 1.7.10 方块状态、挖掘需求、告示牌、容器/流体/能量存储与熔炉进度回答者。
 */
public final class BlockDescribers {

    private static final String NS = Constants.PLUGIN;
    private static final int FURNACE_COOK_TOTAL_TICKS = 200;

    private BlockDescribers() {}

    public static void install(NumenApi numen) {
        numen.answer(Questions.BLOCK, "shape", Describer.of(NS, Shape.class, BlockDescribers::shape));
        numen.answer(Questions.BLOCK, "digging", Describer.of(NS, Digging.class, BlockDescribers::digging));
        numen.answer(Questions.BLOCK, "reach", Describer.of(NS, Reach.class, BlockDescribers::reach));
        numen.answer(Questions.BLOCK, "sign", Describer.of(NS, Sign.class, BlockDescribers::sign));
        numen.answer(Questions.BLOCK, "storage", Describer.of(NS, Storage.class, BlockDescribers::storage));
        numen.answer(Questions.BLOCK, "furnace", Describer.of(NS, Furnace.class, BlockDescribers::furnace));
    }

    public record Shape(
        @Doc("Its metadata/state; present for non-zero metadata blocks.") Optional<Map<String, String>> properties,
        boolean isAir,
        boolean isSolid,
        boolean isLiquid) {}

    private static Shape shape(NumenPlayer her, BlockPos pos) {
        BlockState17 state = BlockState17.of(her.getServerForPlayer(), pos);
        Optional<Map<String, String>> props = Optional.empty();
        if (state.meta() != 0) {
            Map<String, String> map = new LinkedHashMap<>();
            map.put("meta", Integer.toString(state.meta()));
            props = Optional.of(map);
        }
        return new Shape(props, state.isAir(), state.isSolid(), state.isLiquid());
    }

    public record Digging(
        @Doc("How long it takes to dig; negative for unbreakable blocks.") double hardness,
        @Doc("It cannot be broken (bedrock).") boolean unbreakable,
        @Doc("It drops nothing without the right tool.") boolean needsCorrectTool,
        @Doc("The tool in your main hand is the right one for it.") boolean currentHandCorrectTool) {}

    private static Digging digging(NumenPlayer her, BlockPos pos) {
        WorldServer world = her.getServerForPlayer();
        BlockState17 state = BlockState17.of(world, pos);
        float hardness = state.hardness(world, pos);
        boolean needsTool = !state.isAir() && !state.material().isToolNotRequired();
        ItemStack hand = her.getHeldItem();
        boolean canHarvest = !needsTool
            || (!Stacks.isEmpty(hand) && hand.getItem().canHarvestBlock(state.block(), hand));
        return new Digging(hardness, hardness < 0, needsTool, canHarvest);
    }

    public record Reach(@Doc("It is within your reach.") boolean inReach) {}

    private static Reach reach(NumenPlayer her, BlockPos pos) {
        return new Reach(her.mouse().reaches(pos));
    }

    public record Sign(
        @Doc("The four lines on the sign.") List<String> front,
        @Doc("Empty on 1.7.10 single-sided signs.") List<String> back,
        @Doc("Always false on 1.7.10.") boolean waxed) {}

    private static Sign sign(NumenPlayer her, BlockPos pos) {
        TileEntity te = her.getServerForPlayer().getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof TileEntitySign sign) || sign.signText == null) {
            return null;
        }
        List<String> lines = new ArrayList<>(4);
        for (int i = 0; i < 4; i++) {
            lines.add(i < sign.signText.length && sign.signText[i] != null ? sign.signText[i] : "");
        }
        return new Sign(lines, List.of("", "", "", ""), false);
    }

    public record ItemInSlot(@Doc("The slot, counted from 0 within its inventory.") int slot, String item, long count) {}

    public record ItemStorage(
        @Doc("The faces it is reached from (all = no particular face).") List<String> sides,
        @Doc("How many slots it has.") int slots,
        @Doc("One entry per slot that is not empty.") List<ItemInSlot> items) {}

    public record Tank(
        @Doc("What it holds; not there while it is empty.") Optional<String> fluid,
        long amountMb,
        long capacityMb) {}

    public record FluidStorage(List<String> sides, List<Tank> tanks) {}

    public record EnergyStorage(long storedFe, long capacityFe, boolean accepts, boolean provides) {}

    public record Storage(
        Optional<List<ItemStorage>> inventories,
        Optional<List<FluidStorage>> fluids,
        Optional<EnergyStorage> energy,
        @Doc("Other half position when this block is part of a vanilla double chest.") Optional<BlockPos> doubleChestOtherPos) {}

    private static Storage storage(NumenPlayer her, BlockPos pos) {
        WorldServer world = her.getServerForPlayer();
        Storage base = storage(Services.caps().read(world, pos));
        if (base == null) {
            return null;
        }
        Optional<BlockPos> other = findDoubleChestOther(world, pos);
        return other.isEmpty() ? base : new Storage(base.inventories(), base.fluids(), base.energy(), other);
    }

    private static Optional<BlockPos> findDoubleChestOther(WorldServer world, BlockPos pos) {
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof TileEntityChest chest)) {
            return Optional.empty();
        }
        chest.checkForAdjacentChests();
        TileEntityChest adj = chest.adjacentChestXPos != null ? chest.adjacentChestXPos
            : chest.adjacentChestXNeg != null ? chest.adjacentChestXNeg
                : chest.adjacentChestZPos != null ? chest.adjacentChestZPos
                    : chest.adjacentChestZNeg;
        if (adj == null) {
            return Optional.empty();
        }
        return Optional.of(new BlockPos(adj.xCoord, adj.yCoord, adj.zCoord));
    }

    static Storage storage(BlockStorageReading reading) {
        if (reading == null) {
            return null;
        }
        Optional<List<ItemStorage>> inventories = Optional.empty();
        if (!reading.items().isEmpty()) {
            List<ItemStorage> list = new ArrayList<>();
            for (BlockStorageReading.Exposed<BlockStorageReading.ItemInventory> exposed : reading.items()) {
                List<BlockStorageReading.ItemSlot> slots = exposed.storage().slots();
                List<ItemInSlot> items = new ArrayList<>();
                for (int s = 0; s < slots.size(); s++) {
                    BlockStorageReading.ItemSlot slot = slots.get(s);
                    if (!slot.isEmpty()) {
                        items.add(new ItemInSlot(s, slot.id(), slot.count()));
                    }
                }
                list.add(new ItemStorage(exposed.sides(), slots.size(), items));
            }
            inventories = Optional.of(list);
        }
        Optional<List<FluidStorage>> fluids = Optional.empty();
        if (!reading.fluids().isEmpty()) {
            List<FluidStorage> list = new ArrayList<>();
            for (BlockStorageReading.Exposed<BlockStorageReading.FluidTanks> exposed : reading.fluids()) {
                List<Tank> tanks = new ArrayList<>();
                for (BlockStorageReading.FluidTank tank : exposed.storage().tanks()) {
                    tanks.add(new Tank(Optional.ofNullable(tank.id()), tank.amountMb(), tank.capacityMb()));
                }
                list.add(new FluidStorage(exposed.sides(), tanks));
            }
            fluids = Optional.of(list);
        }
        BlockStorageReading.Energy energy = reading.energy();
        if (inventories.isEmpty() && fluids.isEmpty() && energy == null) {
            return null;
        }
        return new Storage(
            inventories,
            fluids,
            energy == null ? Optional.empty()
                : Optional.of(new EnergyStorage(energy.stored(), energy.max(), energy.accepts(), energy.provides())),
            Optional.empty());
    }

    public record Furnace(
        @Countdown @Doc("How long the fuel being burned lasts; only while it burns.") Optional<Integer> fuelSeconds,
        @Doc("How far the item being cooked is; only while one is cooking.") Optional<Integer> cookPercent,
        @Countdown @Doc("How long until it is done.") Optional<Integer> cookSecondsLeft) {}

    private static Furnace furnace(NumenPlayer her, BlockPos pos) {
        TileEntity te = her.getServerForPlayer().getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof TileEntityFurnace furnace)) {
            return null;
        }
        return furnace(furnace.furnaceBurnTime, furnace.furnaceCookTime, FURNACE_COOK_TOTAL_TICKS);
    }

    static Furnace furnace(int burnTicks, int cookTicks, int totalTicks) {
        Optional<Integer> fuel = burnTicks > 0 ? Optional.of(burnTicks) : Optional.empty();
        boolean cooking = cookTicks > 0 && totalTicks > 0;
        if (fuel.isEmpty() && !cooking) {
            return null;
        }
        return new Furnace(
            fuel,
            cooking ? Optional.of(Math.min(100, cookTicks * 100 / totalTicks)) : Optional.empty(),
            cooking && burnTicks > 0 ? Optional.of(Math.max(0, totalTicks - cookTicks)) : Optional.empty());
    }
}
