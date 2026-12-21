package com.liansishen.numen.plugins.gregtech;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import com.liansishen.numen.NumenMod;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.ServerMainThread;
import com.liansishen.numen.api.entity.CompanionFactory;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.permission.PermissionStore;
import com.liansishen.numen.api.agent.loop.Program;
import com.liansishen.numen.api.program.CallObserver;
import com.liansishen.numen.api.program.ClientTransport;
import com.liansishen.numen.api.program.ServerPrograms;
import com.liansishen.numen.api.script.Modules;
import com.liansishen.numen.permission.Edit;
import com.liansishen.numen.permission.Tier;
import com.liansishen.numen.permission.Verb;
import com.liansishen.numen.script.ApiReply;
import com.liansishen.numen.script.ErrorKind;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchMaintenance;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.structure.error.StructureError;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.common.tileentities.machines.multi.MTEBrickedBlastFurnace;
import gregtech.common.tileentities.machines.multi.MTEElectricBlastFurnace;
import gregtech.common.tileentities.machines.multi.steam.MTESteamMacerator;
import gtPlusPlus.xmod.gregtech.api.enums.GregtechItemList;

/**
 * GT5u 多方块实机端到端自检器：仅在 {@code ClientPocRunner} 的 {@code autocheck} 模式下调用。
 * 搭建真实土高炉（BBF）、蒸汽粉碎机（Steam Macerator）与双输入总线 EBF（#1 / #11 + 输入隔离 + 初始未维护 + MV 电池箱供电），
 * 使用真实生存模式 {@link NumenPlayer} 验证拓扑感知、反向归属、维护仓真工具修护、多电路防误投拦截、自动路由与实际产物取出。
 */
public final class GregTechSelfCheck {

    private static final long PHASE_TIMEOUT_MS = 120_000L;

    // IDMetaTool01 数值常量（反射创建工具，避免编译期引入 MetaGeneratedTool 可选模组接口）
    private static final int TOOL_HARD_HAMMER = 12;
    private static final int TOOL_SOFT_MALLET = 14;
    private static final int TOOL_WRENCH = 16;
    private static final int TOOL_CROWBAR = 20;
    private static final int TOOL_SCREWDRIVER = 22;
    private static final int TOOL_SOLDERING_IRON_LV = 160;

    private static final ClientTransport NOOP_TRANSPORT = new ClientTransport() {
        @Override
        public void request(Request request, Consumer<String> done) {
            done.accept(ApiReply.error(ErrorKind.FAILED, "no client transport in self-check", null, null).toString());
        }

        @Override
        public void cancel(String callId) {}
    };

    private enum Phase {
        INIT,
        WAIT_SETTLE,
        RUN_PHASE1,
        WAIT_PHASE1,
        RUN_PHASE2,
        WAIT_PHASE2,
        CLEANUP,
        DONE
    }

    private record SavedBlock(int x, int y, int z, Block block, int meta) {}

    private record ChosenRecipe(int circuit, ItemStack input, String inputKey, int duration, int eut, int temp, int oxygenMb) {}

    private static Phase phase = Phase.INIT;
    private static long phaseStartMs;
    private static int settleTicks;
    private static final AtomicReference<Throwable> failure = new AtomicReference<>();
    private static final AtomicReference<String> receipt = new AtomicReference<>();
    private static volatile boolean serverOpPending;
    private static volatile boolean finished;

    private static final List<SavedBlock> savedBlocks = new ArrayList<>();
    private static WorldServer world;
    private static BlockPos bbfPos;
    private static BlockPos steamPos;
    private static BlockPos ebfPos;
    private static BlockPos ebfBus1Pos;
    private static BlockPos ebfBus2Pos;
    private static BlockPos ebfInputHatchPos;
    private static BlockPos ebfOutputBusPos;
    private static BlockPos ebfMaintPos;
    private static BlockPos ebfEnergyPos;
    private static BlockPos ebfBatteryPos;
    private static UUID companionUuid;
    private static UUID ownerUuid;
    private static NumenPlayer body;

    private static long initialWrenchDmg;
    private static long initialSolderCharge;
    private static int initialSolderWire;
    private static String initialSolderWireKey;
    private static ChosenRecipe ebfRecipe1;
    private static ChosenRecipe ebfRecipe2;
    private static int oxygenCellCount;
    private static String bbfInputKey;
    private static String bbfFuelKey;
    private static String steamCellKey;
    private static String oxygenCellKey;

    private GregTechSelfCheck() {}

    public static void reset() {
        phase = Phase.INIT;
        phaseStartMs = System.currentTimeMillis();
        settleTicks = 0;
        failure.set(null);
        receipt.set(null);
        serverOpPending = false;
        finished = false;
    }

    public static boolean step() {
        if (finished) {
            return true;
        }
        Throwable err = failure.get();
        if (err != null) {
            if (err instanceof RuntimeException re) {
                throw re;
            }
            if (err instanceof Error e) {
                throw e;
            }
            throw new AssertionError("GregTech self-check failed", err);
        }
        if (System.currentTimeMillis() - phaseStartMs > PHASE_TIMEOUT_MS) {
            throw new AssertionError("GregTech self-check timed out in phase " + phase);
        }
        if (serverOpPending) {
            return false;
        }
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null) {
            return false;
        }

        switch (phase) {
            case INIT -> {
                serverOpPending = true;
                ServerMainThread.execute(server, () -> {
                    try {
                        setupArenaAndCompanion(server);
                        settleTicks = 0;
                        phase = Phase.WAIT_SETTLE;
                        phaseStartMs = System.currentTimeMillis();
                    } catch (Throwable t) {
                        failure.set(t);
                    } finally {
                        serverOpPending = false;
                    }
                });
            }
            case WAIT_SETTLE -> {
                settleTicks++;
                if (settleTicks >= 30) {
                    phase = Phase.RUN_PHASE1;
                    phaseStartMs = System.currentTimeMillis();
                }
            }
            case RUN_PHASE1 -> {
                serverOpPending = true;
                ServerMainThread.execute(server, () -> {
                    try {
                        verifyFormedAndLogDiagnostics();
                        launchPhase1();
                        phase = Phase.WAIT_PHASE1;
                        phaseStartMs = System.currentTimeMillis();
                    } catch (Throwable t) {
                        failure.set(t);
                    } finally {
                        serverOpPending = false;
                    }
                });
            }
            case WAIT_PHASE1 -> {
                String rec = receipt.getAndSet(null);
                if (rec != null) {
                    assertLuaOk("phase1", rec);
                    phase = Phase.RUN_PHASE2;
                    phaseStartMs = System.currentTimeMillis();
                }
            }
            case RUN_PHASE2 -> {
                serverOpPending = true;
                ServerMainThread.execute(server, () -> {
                    try {
                        launchPhase2();
                        phase = Phase.WAIT_PHASE2;
                        phaseStartMs = System.currentTimeMillis();
                    } catch (Throwable t) {
                        failure.set(t);
                    } finally {
                        serverOpPending = false;
                    }
                });
            }
            case WAIT_PHASE2 -> {
                String rec = receipt.getAndSet(null);
                if (rec != null) {
                    assertLuaOk("phase2", rec);
                    phase = Phase.CLEANUP;
                    phaseStartMs = System.currentTimeMillis();
                }
            }
            case CLEANUP -> {
                serverOpPending = true;
                ServerMainThread.execute(server, () -> {
                    try {
                        verifyFinalAndCleanup(server);
                        phase = Phase.DONE;
                        finished = true;
                    } catch (Throwable t) {
                        failure.set(t);
                    } finally {
                        serverOpPending = false;
                    }
                });
            }
            case DONE -> {
                return true;
            }
        }
        return false;
    }

    private static void setupArenaAndCompanion(MinecraftServer server) {
        world = server.worldServerForDimension(0);
        ownerUuid = UUID.randomUUID();
        if (!server.getConfigurationManager().playerEntityList.isEmpty()) {
            Object p = server.getConfigurationManager().playerEntityList.get(0);
            if (p instanceof EntityPlayerMP mp) {
                ownerUuid = mp.getUniqueID();
            }
        }
        ChunkCoordinates spawn = world.getSpawnPoint();
        int baseX = spawn.posX + 26;
        int baseY = 5; // 超平坦地面 y=3，底座 y=4，控制器 y=5
        int baseZ = spawn.posZ + 12;

        savedBlocks.clear();
        for (int y = baseY - 2; y <= baseY + 6; y++) {
            for (int x = baseX - 3; x <= baseX + 18; x++) {
                for (int z = baseZ - 4; z <= baseZ + 6; z++) {
                    Block fill = y <= 3 ? Blocks.stone : Blocks.air;
                    saveAndSet(x, y, z, fill, 0);
                }
            }
        }

        // 先放一个临时生存同伴作为真实放置工具人
        companionUuid = UUID.randomUUID();
        body = CompanionFactory.spawn(
            server,
            companionUuid,
            "gt_multi_check",
            ownerUuid,
            world,
            baseX + 6.5,
            4.0,
            baseZ - 2.0);
        body.setGameType(WorldSettings.GameType.SURVIVAL);
        PermissionStore perms = PermissionStore.of(server, ownerUuid);
        for (Verb v : Verb.values()) {
            perms.edit(companionUuid, new Edit.SetTier(v, Tier.ALLOW));
        }
        for (int i = 0; i < body.inventory.mainInventory.length; i++) {
            body.inventory.mainInventory[i] = null;
        }

        // 1. 土高炉（BBF）
        bbfPos = new BlockPos(baseX, baseY, baseZ);
        buildBbf(bbfPos);

        // 2. 蒸汽粉碎机（Steam Macerator）
        steamPos = new BlockPos(baseX + 6, baseY, baseZ);
        buildSteamMacerator(steamPos);

        // 3. 双输入总线 EBF（#1 与第二电路 + 输入隔离 + 初始未维护 + MV 2x2 电池箱供电，紧贴地面 y=3）
        ebfPos = new BlockPos(baseX + 12, baseY - 1, baseZ);
        buildEbf(ebfPos);

        // 动态检索真实配方，记录并挑选快速测试原料
        probeAndSelectRecipes();

        // 发放真实工具、焊料细线、流体单元与原料
        ItemStack wrench = createGtTool(TOOL_WRENCH, Materials.Steel, null);
        ItemStack screwdriver = createGtTool(TOOL_SCREWDRIVER, Materials.Steel, null);
        ItemStack softMallet = createGtTool(TOOL_SOFT_MALLET, Materials.Wood, null);
        ItemStack hardHammer = createGtTool(TOOL_HARD_HAMMER, Materials.Steel, null);
        ItemStack crowbar = createGtTool(TOOL_CROWBAR, Materials.Steel, null);
        ItemStack solderingIron = createGtTool(TOOL_SOLDERING_IRON_LV, Materials.Steel, new long[] { 100000L, 32L, 1L, -1L });
        GTModHandler.chargeElectricItem(solderingIron, 100000, 1, true, false);
        ItemStack solderWire = GTOreDictUnificator.get(OrePrefixes.wireFine, Materials.Tin, 8);
        if (Stacks.isEmpty(solderWire)) {
            solderWire = GTOreDictUnificator.get(OrePrefixes.wireFine, Materials.SolderingAlloy, 8);
        }
        if (Stacks.isEmpty(solderWire)) {
            throw new AssertionError("No fine tin/soldering alloy wire available in OreDict");
        }

        initialWrenchDmg = GregTechDescribers.readToolDurability(wrench) != null
            ? GregTechDescribers.readToolDurability(wrench).used() : 0L;
        initialSolderCharge = GTModHandler.getElectricItemCharge(solderingIron)
            .map(arr -> arr[0]).orElse(0L);
        initialSolderWire = solderWire.stackSize;
        initialSolderWireKey = McRegistries.itemKeyAlwaysMeta(solderWire);

        ItemStack steamCell = GTUtility.fillFluidContainer(Materials.Steam.getGas(1000), ItemList.Cell_Empty.get(1), false, true);
        if (Stacks.isEmpty(steamCell)) {
            throw new AssertionError("Failed to fill Empty Cell with Steam");
        }
        steamCell.stackSize = 4;
        steamCellKey = McRegistries.itemKeyAlwaysMeta(steamCell);

        ItemStack oxygenCell = GTUtility.fillFluidContainer(Materials.Oxygen.getGas(1000), ItemList.Cell_Empty.get(1), false, true);
        if (Stacks.isEmpty(oxygenCell)) {
            throw new AssertionError("Failed to fill Empty Cell with Oxygen");
        }
        oxygenCellCount = Math.min(64, Math.max(4, (ebfRecipe2.oxygenMb() + 999) / 1000 + 1));
        oxygenCell.stackSize = oxygenCellCount;
        oxygenCellKey = McRegistries.itemKeyAlwaysMeta(oxygenCell);

        ItemStack bbfIn = new ItemStack(Items.iron_ingot, 2);
        ItemStack bbfFuel = new ItemStack(Items.coal, 4, 1);
        bbfInputKey = McRegistries.itemKeyAlwaysMeta(bbfIn);
        bbfFuelKey = McRegistries.itemKeyAlwaysMeta(bbfFuel);

        int slot = 0;
        body.inventory.mainInventory[slot++] = wrench;
        body.inventory.mainInventory[slot++] = screwdriver;
        body.inventory.mainInventory[slot++] = softMallet;
        body.inventory.mainInventory[slot++] = hardHammer;
        body.inventory.mainInventory[slot++] = crowbar;
        body.inventory.mainInventory[slot++] = solderingIron;
        body.inventory.mainInventory[slot++] = solderWire;
        body.inventory.mainInventory[slot++] = steamCell;
        body.inventory.mainInventory[slot++] = oxygenCell;
        body.inventory.mainInventory[slot++] = new ItemStack(Blocks.cobblestone, 2);
        body.inventory.mainInventory[slot++] = bbfIn;
        body.inventory.mainInventory[slot++] = bbfFuel;
        body.inventory.mainInventory[slot++] = ebfRecipe1.input().copy();
        body.inventory.mainInventory[slot++] = ebfRecipe2.input().copy();
        body.inventory.currentItem = 0;
        body.inventoryContainer.detectAndSendChanges();

        NumenMod.LOG.info(
            "[NUMEN-CLIENT-POC] GregTech multi arena ready (bbf={}, steam={}, ebf={}, bus1={}, bus2={}, circ2={}, oxyCells={}, solderCharge={}, steamCell={}, oxygenCell={})",
            bbfPos, steamPos, ebfPos, ebfBus1Pos, ebfBus2Pos, ebfRecipe2.circuit(), oxygenCellCount, initialSolderCharge, steamCellKey, oxygenCellKey);
    }

    private static void saveAndSet(int x, int y, int z, Block block, int meta) {
        savedBlocks.add(new SavedBlock(x, y, z, world.getBlock(x, y, z), world.getBlockMetadata(x, y, z)));
        world.setBlock(x, y, z, block, meta, 2);
    }

    private static IGregTechTileEntity placeGt(BlockPos pos, ItemStack stack, ForgeDirection facing) {
        world.setBlock(pos.x(), pos.y(), pos.z(), Blocks.air, 0, 2);
        Block below = world.getBlock(pos.x(), pos.y() - 1, pos.z());
        int belowMeta = world.getBlockMetadata(pos.x(), pos.y() - 1, pos.z());
        boolean addedSupport = false;
        if (world.isAirBlock(pos.x(), pos.y() - 1, pos.z())) {
            world.setBlock(pos.x(), pos.y() - 1, pos.z(), Blocks.stone, 0, 2);
            addedSupport = true;
        }
        boolean placed;
        TileEntity te;
        try {
            ItemStack copy = stack.copy();
            copy.stackSize = 1;
            placed = copy.getItem().onItemUse(copy, body, world, pos.x(), pos.y() - 1, pos.z(), 1, 0.5f, 1.0f, 0.5f);
            te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        } finally {
            if (addedSupport) {
                world.setBlock(pos.x(), pos.y() - 1, pos.z(), below, belowMeta, 2);
            }
        }
        if (!placed || !(te instanceof IGregTechTileEntity gt)) {
            throw new AssertionError("Failed to place GT machine " + McRegistries.itemKeyAlwaysMeta(stack) + " at " + pos + " (placed=" + placed + ", te=" + te + ")");
        }
        if (facing != null) {
            gt.setFrontFacing(facing);
        }
        gt.markDirty();
        world.markBlockForUpdate(pos.x(), pos.y(), pos.z());
        return gt;
    }

    private static void buildBbf(BlockPos ctrl) {
        ItemStack stack = ItemList.Machine_Bricked_BlastFurnace.get(1);
        IGregTechTileEntity gt = placeGt(ctrl, stack, ForgeDirection.NORTH);
        if (!(gt.getMetaTileEntity() instanceof MTEBrickedBlastFurnace bbf)) {
            throw new AssertionError("Expected MTEBrickedBlastFurnace at " + ctrl);
        }
        bbf.construct(stack.copy(), false);
        bbf.onMachineBlockUpdate();
        bbf.mUpdate = 1;
    }

    private static void buildSteamMacerator(BlockPos ctrl) {
        ItemStack stack = GregtechItemList.Controller_SteamMaceratorMulti.get(1);
        IGregTechTileEntity gt = placeGt(ctrl, stack, ForgeDirection.NORTH);
        if (!(gt.getMetaTileEntity() instanceof MTESteamMacerator steam)) {
            throw new AssertionError("Expected MTESteamMacerator at " + ctrl);
        }
        steam.construct(stack.copy(), false);
        // 底排前侧（z = ctrl.z, y = ctrl.y - 1）放三个蒸汽仓室，全部朝 NORTH
        placeGt(new BlockPos(ctrl.x() - 1, ctrl.y() - 1, ctrl.z()), GregtechItemList.Hatch_Input_Bus_Steam.get(1), ForgeDirection.NORTH);
        placeGt(new BlockPos(ctrl.x(), ctrl.y() - 1, ctrl.z()), GregtechItemList.Hatch_Input_Steam.get(1), ForgeDirection.NORTH);
        placeGt(new BlockPos(ctrl.x() + 1, ctrl.y() - 1, ctrl.z()), GregtechItemList.Hatch_Output_Bus_Steam.get(1), ForgeDirection.NORTH);
        steam.onMachineBlockUpdate();
        steam.mUpdate = 1;
    }

    private static void buildEbf(BlockPos ctrl) {
        ItemStack stack = ItemList.Machine_Multi_BlastFurnace.get(1);
        IGregTechTileEntity gt = placeGt(ctrl, stack, ForgeDirection.NORTH);
        if (!(gt.getMetaTileEntity() instanceof MTEElectricBlastFurnace ebf)) {
            throw new AssertionError("Expected MTEElectricBlastFurnace at " + ctrl);
        }
        ebf.construct(stack.copy(), false);
        // 底层仓室布局（控制器在 (x, y, z) 朝 NORTH，结构向 +Z 延伸）
        ebfBus1Pos = new BlockPos(ctrl.x() - 1, ctrl.y(), ctrl.z());
        ebfBus2Pos = new BlockPos(ctrl.x() + 1, ctrl.y(), ctrl.z());
        ebfInputHatchPos = new BlockPos(ctrl.x() - 1, ctrl.y(), ctrl.z() + 1);
        ebfMaintPos = new BlockPos(ctrl.x() - 1, ctrl.y(), ctrl.z() + 2);
        ebfOutputBusPos = new BlockPos(ctrl.x() + 1, ctrl.y(), ctrl.z() + 1);
        ebfEnergyPos = new BlockPos(ctrl.x() + 1, ctrl.y(), ctrl.z() + 2);
        ebfBatteryPos = new BlockPos(ctrl.x() + 2, ctrl.y(), ctrl.z() + 2);

        IGregTechTileEntity bus1 = placeGt(ebfBus1Pos, ItemList.Hatch_Input_Bus_LV.get(1), ForgeDirection.NORTH);
        IGregTechTileEntity bus2 = placeGt(ebfBus2Pos, ItemList.Hatch_Input_Bus_LV.get(1), ForgeDirection.NORTH);
        placeGt(ebfInputHatchPos, ItemList.Hatch_Input_LV.get(1), ForgeDirection.WEST);
        IGregTechTileEntity maintGt = placeGt(ebfMaintPos, ItemList.Hatch_Maintenance.get(1), ForgeDirection.WEST);
        placeGt(ebfOutputBusPos, ItemList.Hatch_Output_Bus_LV.get(1), ForgeDirection.EAST);
        placeGt(ebfEnergyPos, ItemList.Hatch_Energy_MV.get(1), ForgeDirection.EAST);

        // MV 2x2 电池箱 + 2 块已充电 MV 锂电池（直接贴在 MV 能源仓东侧，朝 WEST 输出 2A MV = 256 EU/t）
        IGregTechTileEntity batBuf = placeGt(ebfBatteryPos, ItemList.Battery_Buffer_2by2_MV.get(1), ForgeDirection.WEST);
        for (int i = 0; i < 2; i++) {
            ItemStack mvBattery = ItemList.Battery_RE_MV_Lithium.get(1);
            GTModHandler.chargeElectricItem(mvBattery, 400000, 2, true, false);
            batBuf.setInventorySlotContents(i, mvBattery);
        }
        batBuf.markDirty();

        // 顶部消声仓确保无遮挡
        BlockPos mufflerPos = new BlockPos(ctrl.x(), ctrl.y() + 3, ctrl.z() + 1);
        placeGt(mufflerPos, ItemList.Hatch_Muffler_LV.get(1), ForgeDirection.UP);
        world.setBlock(mufflerPos.x(), mufflerPos.y() + 1, mufflerPos.z(), Blocks.air, 0, 2);

        // Bus #1 初始设电路 #1，Bus #2 初始不设电路（由 phase1 实测 set_circuit(ebf, 11, {bus = 2})）
        if (bus1.getMetaTileEntity() instanceof gregtech.api.interfaces.IConfigurationCircuitSupport ccs1) {
            bus1.setInventorySlotContents(ccs1.getCircuitSlot(), GTUtility.getIntegratedCircuit(1));
            bus1.markDirty();
        }
        if (bus2.getMetaTileEntity() instanceof gregtech.api.interfaces.IConfigurationCircuitSupport ccs2) {
            bus2.setInventorySlotContents(ccs2.getCircuitSlot(), null);
            bus2.markDirty();
        }

        // 确保 EBF 初始全 6 项未维护且开启输入隔离
        ebf.mWrench = false;
        ebf.mScrewdriver = false;
        ebf.mSoftMallet = false;
        ebf.mHardHammer = false;
        ebf.mSolderingTool = false;
        ebf.mCrowbar = false;
        if (maintGt.getMetaTileEntity() instanceof MTEHatchMaintenance mh) {
            mh.mWrench = false;
            mh.mScrewdriver = false;
            mh.mSoftMallet = false;
            mh.mHardHammer = false;
            mh.mSolderingTool = false;
            mh.mCrowbar = false;
        }
        if (ebf.supportsInputSeparation()) {
            ebf.setInputSeparation(true);
        }
        ebf.onMachineBlockUpdate();
        ebf.mUpdate = 1;
    }

    private static void verifyFormedAndLogDiagnostics() {
        checkMultiFormed(bbfPos, "BBF");
        checkMultiFormed(steamPos, "SteamMacerator");
        checkMultiFormed(ebfPos, "EBF");
    }

    private static void checkMultiFormed(BlockPos pos, String label) {
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof IGregTechTileEntity gt)) {
            throw new AssertionError(label + " missing GT tile at " + pos);
        }
        IMetaTileEntity mte = gt.getMetaTileEntity();
        if (mte instanceof MTEBrickedBlastFurnace bbf) {
            if (!bbf.mMachine) {
                throw new AssertionError(label + " failed to form at " + pos);
            }
            NumenMod.LOG.info("[NUMEN-CLIENT-POC] {} formed OK at {}", label, pos);
            return;
        }
        if (mte instanceof MTEMultiBlockBase multi) {
            if (!multi.mMachine) {
                List<StructureError> errors = new ArrayList<>();
                multi.checkMachine(gt, multi.getStackInSlot(1), errors);
                List<String> errorTexts = errors.stream().map(StructureError::getDisplayString).toList();
                throw new AssertionError(label + " failed to form at " + pos + " errors=" + errorTexts);
            }
            if (multi instanceof gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase<?> steam) {
                NumenMod.LOG.info(
                    "[NUMEN-CLIENT-POC] {} formed OK at {} (steamHatches: inBus={}, outBus={}, inFluid={})",
                    label,
                    pos,
                    steam.mSteamInputs.size(),
                    steam.mSteamOutputs.size(),
                    steam.mSteamInputFluids.size());
                return;
            }
            NumenMod.LOG.info(
                "[NUMEN-CLIENT-POC] {} formed OK at {} (hatches: inBus={}, outBus={}, inHatch={}, outHatch={}, energy={}, maint={}, muffler={})",
                label,
                pos,
                multi.mInputBusses.size(),
                multi.mOutputBusses.size(),
                multi.mInputHatches.size(),
                multi.mOutputHatches.size(),
                multi.mEnergyHatches.size(),
                multi.mMaintenanceHatches.size(),
                multi.mMufflerHatches.size());
        }
    }

    private static void probeAndSelectRecipes() {
        // 日志输出含铁锭/熟铁的土高炉配方（最多 16 条）
        int bbfCount = 0;
        for (GTRecipe r : RecipeMaps.primitiveBlastRecipes.getAllRecipes()) {
            boolean matchIron = false;
            if (r.mInputs != null) {
                for (ItemStack st : r.mInputs) {
                    if (st == null || st.getItem() == null) {
                        continue;
                    }
                    String key = McRegistries.itemKeyAlwaysMeta(st).toLowerCase();
                    String name = GregTechDescribers.gtItemName(st).toLowerCase();
                    if (key.contains("iron_ingot") || name.contains("wrought iron") || name.contains("iron ingot")) {
                        matchIron = true;
                        break;
                    }
                }
            }
            if (matchIron && bbfCount++ < 16) {
                NumenMod.LOG.info("[NUMEN-CLIENT-POC] BBF iron recipe: in={} out={} dur={}",
                    fmtStacks(r.mInputs), fmtStacks(r.mOutputs), r.mDuration);
            }
        }
        // 日志输出圆石粉碎机配方
        for (GTRecipe r : RecipeMaps.maceratorRecipes.getAllRecipes()) {
            if (r.mInputs != null && r.mInputs.length == 1 && r.mInputs[0] != null
                && r.mInputs[0].getItem() == Item.getItemFromBlock(Blocks.cobblestone)) {
                NumenMod.LOG.info("[NUMEN-CLIENT-POC] SteamMacerator cobble recipe: out={} dur={} eut={}",
                    fmtStacks(r.mOutputs), r.mDuration, r.mEUt);
            }
        }

        // 打印最多 25 条 <=1800K <=128 EU/t 且满足（含 Oxygen / 电路>=2 / 产物含 Steel）的高炉配方
        int diagCount = 0;
        List<ChosenRecipe> c1 = new ArrayList<>();
        List<ChosenRecipe> c11Oxy = new ArrayList<>();
        List<ChosenRecipe> cAnyOxy = new ArrayList<>();
        List<ChosenRecipe> c11NoFluid = new ArrayList<>();
        List<ChosenRecipe> cAnyNoFluid = new ArrayList<>();

        for (GTRecipe r : RecipeMaps.blastFurnaceRecipes.getAllRecipes()) {
            if (r.mSpecialValue > 1800 || r.mEUt > 128 || r.mInputs == null || r.mOutputs == null) {
                continue;
            }
            int circ = -1;
            ItemStack mainIn = null;
            int nonCircuitItems = 0;
            for (ItemStack st : r.mInputs) {
                if (st == null || st.getItem() == null) {
                    continue;
                }
                String key = McRegistries.itemId(st.getItem());
                if ("gregtech:gt.integrated_circuit".equals(key)) {
                    circ = st.getItemDamage();
                } else {
                    nonCircuitItems++;
                    mainIn = st;
                }
            }
            boolean noFluid = r.mFluidInputs == null || r.mFluidInputs.length == 0 || r.mFluidInputs[0] == null;
            boolean noFluidOut = true;
            if (r.mFluidOutputs != null) {
                for (FluidStack fo : r.mFluidOutputs) {
                    if (fo != null && fo.amount > 0) {
                        noFluidOut = false;
                        break;
                    }
                }
            }
            if (!noFluidOut || r.mFakeRecipe) {
                continue;
            }
            int nonNullOuts = 0;
            if (r.mOutputs != null) {
                for (ItemStack out : r.mOutputs) {
                    if (out != null && out.getItem() != null) {
                        nonNullOuts++;
                    }
                }
            }
            if (nonNullOuts == 0 || nonNullOuts > 2) {
                continue;
            }
            int oxygenMb = -1;
            if (r.mFluidInputs != null && r.mFluidInputs.length == 1 && r.mFluidInputs[0] != null
                && r.mFluidInputs[0].getFluid() == Materials.Oxygen.getGas(1).getFluid()) {
                oxygenMb = r.mFluidInputs[0].amount;
            }
            boolean outSteel = false;
            for (ItemStack out : r.mOutputs) {
                if (out != null && out.getItem() != null
                    && GregTechDescribers.gtItemName(out).toLowerCase().contains("steel")) {
                    outSteel = true;
                    break;
                }
            }
            if ((oxygenMb > 0 || circ >= 2 || outSteel) && diagCount++ < 25) {
                NumenMod.LOG.info(
                    "[NUMEN-CLIENT-POC] EBF diag: circ={} in={} fluids={} out={} outFluids={} dur={} eut={} temp={}",
                    circ, fmtStacks(r.mInputs), fmtFluids(r.mFluidInputs), fmtStacks(r.mOutputs),
                    fmtFluids(r.mFluidOutputs), r.mDuration, r.mEUt, r.mSpecialValue);
            }

            if (nonCircuitItems != 1 || mainIn == null || mainIn.stackSize <= 0 || mainIn.stackSize > 4) {
                continue;
            }
            if (circ == 1 && noFluid) {
                // 优先保留纯固体且非特殊元数据的配方；先诊断输出
                if (r.mDuration <= 1200) {
                    c1.add(new ChosenRecipe(1, mainIn.copy(), McRegistries.itemKeyAlwaysMeta(mainIn), r.mDuration, r.mEUt, r.mSpecialValue, 0));
                }
            } else if (circ == 11 && oxygenMb > 0 && oxygenMb <= 4000) {
                c11Oxy.add(new ChosenRecipe(11, mainIn.copy(), McRegistries.itemKeyAlwaysMeta(mainIn), r.mDuration, r.mEUt, r.mSpecialValue, oxygenMb));
            } else if (circ >= 2 && oxygenMb > 0 && oxygenMb <= 4000) {
                cAnyOxy.add(new ChosenRecipe(circ, mainIn.copy(), McRegistries.itemKeyAlwaysMeta(mainIn), r.mDuration, r.mEUt, r.mSpecialValue, oxygenMb));
            } else if (circ == 11 && noFluid) {
                c11NoFluid.add(new ChosenRecipe(11, mainIn.copy(), McRegistries.itemKeyAlwaysMeta(mainIn), r.mDuration, r.mEUt, r.mSpecialValue, 0));
            } else if (circ >= 2 && noFluid) {
                cAnyNoFluid.add(new ChosenRecipe(circ, mainIn.copy(), McRegistries.itemKeyAlwaysMeta(mainIn), r.mDuration, r.mEUt, r.mSpecialValue, 0));
            }
        }
        Comparator<ChosenRecipe> byDur = Comparator.comparingInt(ChosenRecipe::duration);
        c1.sort(byDur);
        c11Oxy.sort(byDur);
        cAnyOxy.sort(byDur);
        c11NoFluid.sort(byDur);
        cAnyNoFluid.sort(byDur);

        List<ChosenRecipe> chosen2Pool = !c11Oxy.isEmpty() ? c11Oxy
            : (!cAnyOxy.isEmpty() ? cAnyOxy
                : (!c11NoFluid.isEmpty() ? c11NoFluid : cAnyNoFluid));
        String poolName = !c11Oxy.isEmpty() ? "c11Oxy"
            : (!cAnyOxy.isEmpty() ? "cAnyOxy"
                : (!c11NoFluid.isEmpty() ? "c11NoFluid" : "cAnyNoFluid"));

        for (int i = 0; i < Math.min(5, c1.size()); i++) {
            ChosenRecipe r = c1.get(i);
            NumenMod.LOG.info("[NUMEN-CLIENT-POC] EBF #1 candidate: {} x{} dur={} eut={} temp={}",
                r.inputKey(), r.input().stackSize, r.duration(), r.eut(), r.temp());
        }
        for (int i = 0; i < Math.min(5, chosen2Pool.size()); i++) {
            ChosenRecipe r = chosen2Pool.get(i);
            NumenMod.LOG.info("[NUMEN-CLIENT-POC] EBF #2 ({}) candidate: circ={} {} x{} oxy={}mB dur={} eut={} temp={}",
                poolName, r.circuit(), r.inputKey(), r.input().stackSize, r.oxygenMb(), r.duration(), r.eut(), r.temp());
        }
        if (c1.isEmpty() || chosen2Pool.isEmpty()) {
            throw new AssertionError(
                "Could not find <=1800K <=128 EU/t EBF recipes (c1=" + c1.size()
                    + ", c11Oxy=" + c11Oxy.size()
                    + ", cAnyOxy=" + cAnyOxy.size()
                    + ", c11NoFluid=" + c11NoFluid.size()
                    + ", cAnyNoFluid=" + cAnyNoFluid.size() + ")");
        }
        // 避免 bartworks 特殊元数据/隐藏配方（例如需要额外条件），若存在 gregtech: 原生短配方优先选用
        ebfRecipe1 = c1.stream()
            .filter(r -> r.inputKey().startsWith("gregtech:"))
            .findFirst()
            .orElse(c1.get(0));
        ebfRecipe2 = chosen2Pool.get(0);
        NumenMod.LOG.info(
            "[NUMEN-CLIENT-POC] Selected EBF recipes: bus1(circ=1)={} x{} ({}t), bus2(circ={}, pool={})={} x{} oxy={}mB ({}t)",
            ebfRecipe1.inputKey(), ebfRecipe1.input().stackSize, ebfRecipe1.duration(),
            ebfRecipe2.circuit(), poolName, ebfRecipe2.inputKey(), ebfRecipe2.input().stackSize,
            ebfRecipe2.oxygenMb(), ebfRecipe2.duration());
    }

    private static String fmtFluids(FluidStack[] fluids) {
        if (fluids == null) {
            return "[]";
        }
        List<String> out = new ArrayList<>();
        for (FluidStack f : fluids) {
            if (f != null && f.getFluid() != null) {
                out.add(McRegistries.fluidId(f.getFluid()) + "x" + f.amount + "mB");
            }
        }
        return out.toString();
    }

    private static String fmtStacks(ItemStack[] stacks) {
        if (stacks == null) {
            return "[]";
        }
        List<String> out = new ArrayList<>();
        for (ItemStack s : stacks) {
            if (s != null && s.getItem() != null) {
                out.add(McRegistries.itemKeyAlwaysMeta(s) + "x" + s.stackSize);
            }
        }
        return out.toString();
    }

    private static ItemStack createGtTool(int metaId, Materials primary, long[] electric) {
        try {
            Class<?> tool01 = Class.forName("gregtech.common.items.MetaGeneratedTool01");
            Field instField = tool01.getField("INSTANCE");
            Object inst = instField.get(null);
            Class<?> metaTool = Class.forName("gregtech.api.items.MetaGeneratedTool");
            Method getWithStats = metaTool.getMethod(
                "getToolWithStats", int.class, int.class, Materials.class, Materials.class, long[].class);
            ItemStack st = (ItemStack) getWithStats.invoke(inst, metaId, 1, primary, primary, electric);
            if (Stacks.isEmpty(st)) {
                throw new AssertionError("getToolWithStats returned empty for metaId=" + metaId);
            }
            return st;
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to create GT tool metaId=" + metaId, e);
        }
    }

    private static String posLua(BlockPos p) {
        return "{x=" + p.x() + ",y=" + p.y() + ",z=" + p.z() + "}";
    }

    private static void launchPhase1() {
        String script = """
            local bbf = %s
            local steam = %s
            local ebf = %s
            local bus1 = %s
            local bus2 = %s
            local circ2 = %d

            local scan = gregtech.scan_machines({radius = 32, kind = "multiblock"})
            assert(#scan >= 3, "expected >=3 multiblocks, got " .. #scan)

            -- 1. 土高炉：controller I/O 模式，投 2 铁锭 + 4 木炭启动并验证直连 take
            local bbfMb = gregtech.multiblock(bbf)
            assert(bbfMb.formed and bbfMb.io_mode == "controller", "BBF mismatch: formed=" .. tostring(bbfMb.formed) .. " io=" .. tostring(bbfMb.io_mode))
            local p1 = gregtech.put(bbf, "%s", 2)
            local p2 = gregtech.put(bbf, "%s", 4)
            assert(p1 == 2 and p2 == 4, "BBF put failed: " .. tostring(p1) .. "," .. tostring(p2))
            local bbfRunning = false
            for i = 1, 20 do
                local st = gregtech.machine(bbf)
                if st.active and st.progress > 0 then
                    bbfRunning = true
                    break
                end
                minecraft.wait(0.25)
            end
            assert(bbfRunning, "BBF did not start active processing")
            local bbfBack = gregtech.take(bbf, 1, {role = "input"})
            assert(#bbfBack >= 1 and bbfBack[1].count == 1, "BBF direct controller take failed")

            -- 2. 蒸汽粉碎机：自动路由蒸汽仓与蒸汽输入/输出总线
            local sMb = gregtech.multiblock(steam)
            assert(sMb.formed and sMb.io_mode == "hatches", "Steam macerator mismatch")
            local fRes = gregtech.fill_fluid(steam, "%s", 4)
            assert(fRes.transferred_mb >= 1000, "Steam fill failed: " .. tostring(fRes.transferred_mb))
            local sp = gregtech.put(steam, "minecraft:cobblestone", 2)
            assert(sp == 2, "Steam put failed: " .. tostring(sp))

            local steamDone = false
            for i = 1, 40 do
                local m = gregtech.multiblock(steam)
                for _, h in ipairs(m.hatches) do
                    if h.role == "output_bus" and h.occupied_slots > 0 then
                        steamDone = true
                        break
                    end
                end
                if steamDone then break end
                minecraft.wait(0.5)
            end
            assert(steamDone, "Steam macerator did not produce output in time")
            local steamOut = gregtech.take_output(steam)
            assert(#steamOut >= 1, "Steam take_output empty")

            -- 3. EBF 拓扑、反向归属、维护状态与多总线 set_circuit 保护
            local eMb = gregtech.multiblock(ebf)
            assert(eMb.formed and eMb.io_mode == "hatches", "EBF not formed")
            assert(eMb.heating_capacity and eMb.heating_capacity >= 1800, "EBF heat too low: " .. tostring(eMb.heating_capacity))
            assert(eMb.muffler_obstructed == false, "EBF muffler should not be obstructed")
            assert(eMb.input_separation == true, "EBF input separation should be true")
            assert(#eMb.maintenance_issues == 6, "expected 6 initial maintenance issues, got " .. #eMb.maintenance_issues)

            local bus1Idx, bus2Idx = nil, nil
            for _, h in ipairs(eMb.hatches) do
                if h.role == "input_bus" then
                    if h.pos.x == bus1.x and h.pos.y == bus1.y and h.pos.z == bus1.z then
                        bus1Idx = h.index
                    elseif h.pos.x == bus2.x and h.pos.y == bus2.y and h.pos.z == bus2.z then
                        bus2Idx = h.index
                    end
                end
            end
            assert(bus1Idx and bus2Idx, "could not locate bus1/bus2 indices in hatches")

            local revMb = gregtech.multiblock(bus2)
            assert(revMb.pos.x == ebf.x and revMb.pos.y == ebf.y and revMb.pos.z == ebf.z, "reverse multiblock lookup failed")
            local revM = gregtech.machine(bus2)
            assert(revM.controller_pos and revM.controller_pos.x == ebf.x and revM.controller_pos.z == ebf.z, "machine.controller_pos mismatch")

            local okAmbCirc, errAmbCirc = pcall(function() gregtech.set_circuit(ebf, circ2) end)
            assert(not okAmbCirc, "expected ambiguous set_circuit without bus to fail")
            local setC = gregtech.set_circuit(ebf, circ2, {bus = bus2Idx})
            assert(setC == circ2, "set_circuit bus=" .. tostring(bus2Idx) .. " failed: " .. tostring(setC))

            local mRes = gregtech.maintain(ebf, {duct_tape = "never"})
            assert(mRes.repaired and #mRes.remaining == 0, "EBF maintain failed: " .. tostring(mRes.hint))
            local afterMaint = gregtech.multiblock(ebf)
            local reenabled = false
            if not afterMaint.allowed_to_work then
                assert(mRes.hint and string.find(mRes.hint, "soft_mallet", 1, true), "expected soft_mallet hint when controller disabled after maintain, got: " .. tostring(mRes.hint))
                local sm = gregtech.use_tool(ebf, "soft_mallet")
                assert(sm.allowed_to_work == true, "soft_mallet failed to re-enable EBF: " .. tostring(sm.allowed_to_work))
                reenabled = true
            end
            return "phase1_ok:steam=" .. steamOut[1].count .. ",fixed=" .. #mRes.fixed .. ",reenabled=" .. tostring(reenabled) .. ",b1=" .. bus1Idx .. ",b2=" .. bus2Idx
            """.formatted(
            posLua(bbfPos),
            posLua(steamPos),
            posLua(ebfPos),
            posLua(ebfBus1Pos),
            posLua(ebfBus2Pos),
            ebfRecipe2.circuit(),
            bbfInputKey,
            bbfFuelKey,
            steamCellKey);

        launchLua("gregtech-selfcheck-1", script);
    }

    private static void launchLua(String tag, String script) {
        UUID owner = body.getOwnerUuid() != null ? body.getOwnerUuid() : body.getUniqueID();
        receipt.set(null);
        // 必须传 reportsToModel=true，否则 ServerPrograms.watch 会忽略 Job（如 minecraft.wait）的 task_finished 导致协程永久挂死
        ServerPrograms.run(
            body,
            body.getUniqueID(),
            owner,
            new ServerPrograms.Request(Program.newId(), script, tag, Modules.of(body.getUniqueID()), true),
            NOOP_TRANSPORT,
            CallObserver.NONE,
            () -> {},
            outcome -> receipt.set(outcome.receipt()));
    }

    private static void launchPhase2() {
        String script = """
            local ebf = %s
            local bus1 = %s
            local bus2 = %s
            local circ2 = %d
            local oxyCells = %d

            -- 1. 确认未指定 circuit/bus 时拒绝猜测
            local okGuess, errGuess = pcall(function() gregtech.put(ebf, "%s", 1) end)
            assert(not okGuess, "expected put without circuit/bus to fail on dual-circuit EBF")

            -- 2. 等待 MV 2x2 电池箱给能源仓真实供电
            local powered = false
            for i = 1, 20 do
                local m = gregtech.multiblock(ebf)
                if m.energy_stored > 0 then
                    powered = true
                    break
                end
                minecraft.wait(0.25)
            end
            assert(powered, "EBF energy hatch did not receive EU from MV battery buffer")

            -- 3. 自动路由灌氧气
            local oxy = gregtech.fill_fluid(ebf, "%s", oxyCells)
            assert(oxy.transferred_mb >= 1000, "EBF oxygen fill failed: " .. tostring(oxy.transferred_mb))

            -- 4. 按第二电路精准投料到 Bus #2（校验 Bus #1 仍空，Bus #2 有料或已立即开炉）
            local r2 = gregtech.put(ebf, "%s", %d, {circuit = circ2})
            assert(r2 == %d, "EBF put circuit " .. circ2 .. " moved " .. tostring(r2))
            local b2 = gregtech.machine(bus2)
            local b1After2 = gregtech.machine(bus1)
            local ebfAfter2 = gregtech.multiblock(ebf)
            local b2Has = false
            for _, s in ipairs(b2.slots) do if s.role == "input" and s.count > 0 then b2Has = true end end
            assert(b2Has or ebfAfter2.active, "Bus #2 did not receive circuit #" .. circ2 .. " item and EBF is not active")
            for _, s in ipairs(b1After2.slots) do
                if s.role == "input" then
                    assert(s.count == 0, "Bus #1 should still be empty after routing circuit #" .. circ2)
                end
            end

            -- 5. 等待能量与配方产出（最多 45s），然后取出
            local ebfDone = false
            for i = 1, 90 do
                local m = gregtech.multiblock(ebf)
                for _, h in ipairs(m.hatches) do
                    if h.role == "output_bus" and h.occupied_slots > 0 then
                        ebfDone = true
                        break
                    end
                end
                if ebfDone then break end
                minecraft.wait(0.5)
            end
            if not ebfDone then
                local dm = gregtech.multiblock(ebf)
                local db = gregtech.machine(ebf)
                local db2 = gregtech.machine(bus2)
                local parts = {
                    "formed=" .. tostring(dm.formed),
                    "active=" .. tostring(dm.active),
                    "allowed=" .. tostring(dm.allowed_to_work),
                    "prog=" .. tostring(dm.progress) .. "/" .. tostring(dm.max_progress),
                    "eut=" .. tostring(dm.eut),
                    "eu=" .. tostring(dm.energy_stored) .. "/" .. tostring(dm.energy_capacity),
                    "maxInEu=" .. tostring(dm.max_input_eu),
                    "heat=" .. tostring(dm.heating_capacity),
                    "mufflerBlocked=" .. tostring(dm.muffler_obstructed),
                    "maint=" .. table.concat(dm.maintenance_issues or {}, ","),
                    "info=" .. table.concat(dm.info_lines or {}, " | "),
                    "shutdown=" .. tostring(minecraft.block(ebf).gt_shutdown_reason),
                    "bus2Occ=" .. tostring((function() local n=0; for _,s in ipairs(db2.slots) do if s.role=="input" and s.count>0 then n=n+s.count end end; return n end)()),
                    "bus2Circ=" .. tostring(db2.circuit),
                    "batEu=" .. tostring(gregtech.machine({x=ebf.x+2,y=ebf.y,z=ebf.z+2}).eu_stored),
                    "batSlots=" .. tostring((function() local bt=gregtech.machine({x=ebf.x+2,y=ebf.y,z=ebf.z+2}); local t={}; for _,s in ipairs(bt.slots) do if s.count>0 then t[#t+1]=tostring(s.item).."x"..s.count end end; return table.concat(t,",") end)()),
                }
                error("EBF circuit #" .. circ2 .. " did not produce output in time: " .. table.concat(parts, "; "))
            end
            local out2 = gregtech.take_output(ebf)
            assert(#out2 >= 1, "EBF take_output empty")

            -- 6. 验证 Bus #1 ({circuit = 1}) 精准投料（校验 Bus #2 未被误投，Bus #1 有料或已开炉）
            local r1 = gregtech.put(ebf, "%s", %d, {circuit = 1})
            assert(r1 == %d, "EBF put circuit 1 moved " .. tostring(r1))
            local b1 = gregtech.machine(bus1)
            local b2After1 = gregtech.machine(bus2)
            local ebfAfter1 = gregtech.multiblock(ebf)
            local b1Has = false
            for _, s in ipairs(b1.slots) do if s.role == "input" and s.count > 0 then b1Has = true end end
            assert(b1Has or ebfAfter1.active, "Bus #1 did not receive circuit #1 item and EBF is not active")
            for _, s in ipairs(b2After1.slots) do
                if s.role == "input" then
                    assert(s.count == 0, "Bus #2 should stay empty after routing circuit #1")
                end
            end

            -- 7. 等待 Bus #1 (circuit #1) 产出（按配方时长动态给足轮询）并取出，确保双电路全部产出闭环
            local ebf1Done = false
            local ebf1WaitSteps = %d
            for i = 1, ebf1WaitSteps do
                local m = gregtech.multiblock(ebf)
                for _, h in ipairs(m.hatches) do
                    if h.role == "output_bus" and h.occupied_slots > 0 then
                        ebf1Done = true
                        break
                    end
                end
                if ebf1Done then break end
                minecraft.wait(0.5)
            end
            if not ebf1Done then
                local dm = gregtech.multiblock(ebf)
                local db1 = gregtech.machine(bus1)
                local b1Items = {}
                for _, s in ipairs(db1.slots) do
                    if s.role == "input" and s.count > 0 then
                        b1Items[#b1Items + 1] = tostring(s.item) .. "x" .. s.count
                    end
                end
                error("EBF circuit #1 did not produce output in time: formed=" .. tostring(dm.formed)
                    .. "; active=" .. tostring(dm.active)
                    .. "; allowed=" .. tostring(dm.allowed_to_work)
                    .. "; prog=" .. tostring(dm.progress) .. "/" .. tostring(dm.max_progress)
                    .. "; eu=" .. tostring(dm.energy_stored) .. "/" .. tostring(dm.energy_capacity)
                    .. "; bus1Circ=" .. tostring(db1.circuit)
                    .. "; bus1Items=" .. table.concat(b1Items, ",")
                    .. "; info=" .. table.concat(dm.info_lines or {}, " | ")
                    .. "; shutdown=" .. tostring(minecraft.block(ebf).gt_shutdown_reason))
            end
            local out1 = gregtech.take_output(ebf)
            assert(#out1 >= 1, "EBF circuit #1 take_output empty")

            return "phase2_ok:out2=" .. out2[1].item .. "x" .. out2[1].count .. ",out1=" .. out1[1].item .. "x" .. out1[1].count .. ",circ2=" .. circ2
            """.formatted(
            posLua(ebfPos),
            posLua(ebfBus1Pos),
            posLua(ebfBus2Pos),
            ebfRecipe2.circuit(),
            oxygenCellCount,
            ebfRecipe2.inputKey(),
            oxygenCellKey,
            ebfRecipe2.inputKey(),
            ebfRecipe2.input().stackSize,
            ebfRecipe2.input().stackSize,
            ebfRecipe1.inputKey(),
            ebfRecipe1.input().stackSize,
            ebfRecipe1.input().stackSize,
            Math.max(50, (ebfRecipe1.duration() / 10) + 40));

        launchLua("gregtech-selfcheck-2", script);
    }

    private static void verifyFinalAndCleanup(MinecraftServer server) {
        // 验证真实损耗：扳手耐久增加、电烙铁电量减少、焊料细线消耗
        long wrenchUsedNow = 0L;
        long solderChargeNow = 0L;
        int solderWireNow = 0;
        for (ItemStack st : body.inventory.mainInventory) {
            if (Stacks.isEmpty(st)) {
                continue;
            }
            if (GTUtility.isStackInList(st, GregTechAPI.sWrenchList)) {
                var reading = GregTechDescribers.readToolDurability(st);
                if (reading != null) {
                    wrenchUsedNow = reading.used();
                }
            }
            if (GTUtility.isStackInList(st, GregTechAPI.sSolderingToolList)) {
                solderChargeNow = GTModHandler.getElectricItemCharge(st).map(a -> a[0]).orElse(0L);
            }
            if (initialSolderWireKey != null && initialSolderWireKey.equals(McRegistries.itemKeyAlwaysMeta(st))) {
                solderWireNow += st.stackSize;
            }
        }
        if (wrenchUsedNow <= initialWrenchDmg) {
            throw new AssertionError("Wrench durability did not increase: before=" + initialWrenchDmg + " after=" + wrenchUsedNow);
        }
        if (solderChargeNow >= initialSolderCharge) {
            throw new AssertionError("Soldering iron charge did not decrease: before=" + initialSolderCharge + " after=" + solderChargeNow);
        }
        if (solderWireNow >= initialSolderWire) {
            throw new AssertionError("Soldering wire was not consumed: before=" + initialSolderWire + " after=" + solderWireNow);
        }

        String summary = "wrenchDmg=" + wrenchUsedNow + ", solderCharge=" + initialSolderCharge + "->" + solderChargeNow
            + ", solderWire=" + initialSolderWire + "->" + solderWireNow
            + ", ebf#1=" + ebfRecipe1.inputKey() + "(" + ebfRecipe1.duration() + "t)"
            + ", ebf#" + ebfRecipe2.circuit() + "=" + ebfRecipe2.inputKey() + "(" + ebfRecipe2.duration() + "t)";

        if (body != null) {
            server.getConfigurationManager().playerLoggedOut(body);
            body = null;
        }
        for (int i = savedBlocks.size() - 1; i >= 0; i--) {
            SavedBlock sb = savedBlocks.get(i);
            world.setBlock(sb.x, sb.y, sb.z, sb.block, sb.meta, 2);
        }
        savedBlocks.clear();
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] GregTech plugin verified ({})", summary);
    }

    private static void assertLuaOk(String tag, String replyJson) {
        JsonObject obj = JsonParser.parseString(replyJson).getAsJsonObject();
        boolean ok = obj.has("success") && obj.get("success").getAsBoolean();
        String msg = obj.has("message") ? obj.get("message").getAsString() : replyJson;
        if (!ok) {
            throw new AssertionError("GregTech self-check " + tag + " Lua failed: " + replyJson);
        }
        NumenMod.LOG.info("[NUMEN-CLIENT-POC] GregTech {} OK: {}", tag, msg);
    }
}
