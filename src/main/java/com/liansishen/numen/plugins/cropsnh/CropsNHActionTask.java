package com.liansishen.numen.plugins.cropsnh;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldServer;

import com.gtnewhorizon.cropsnh.api.ISeedData;
import com.gtnewhorizon.cropsnh.farming.registries.SoilRegistry;
import com.gtnewhorizon.cropsnh.init.CropsNHBlocks;
import com.gtnewhorizon.cropsnh.items.ItemGenericSeed;
import com.gtnewhorizon.cropsnh.tileentity.TileEntityCropSticks;
import com.gtnewhorizon.cropsnh.utility.CropsNHUtils;
import com.liansishen.numen.api.compat.BlockHit;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.Faces;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.permission.Action;
import com.liansishen.numen.api.permission.GatedAct.Permit;
import com.liansishen.numen.api.permission.GatedAct.PermitState;
import com.liansishen.numen.api.task.TaskState;
import com.liansishen.numen.plugins.cropsnh.CropsNHActionTaskRecord.ActionKind;
import com.liansishen.numen.plugins.minecraft.FailureType;
import com.liansishen.numen.plugins.minecraft.act.Interaction;
import com.liansishen.numen.plugins.minecraft.task.base.InReachTask;
import com.liansishen.numen.plugins.minecraft.task.base.Precondition;
import com.liansishen.numen.plugins.minecraft.task.move.Arrival;

/**
 * CropsNH 作物架真实工具走近交互执行器。
 *
 * <p>关键细节：
 * <ul>
 *   <li>靠近作物架时自动关闭奔跑防止踩踏；</li>
 *   <li>{@code ItemCropSticks.placeBlockAt} 故意返回 {@code false}，铺架结果以世界状态复检为准；</li>
 *   <li>{@code uproot} 不走 {@code Mouse.dig}，而是经权限校验后调用 {@code blockCropSticks.onBlockClicked} 保留单架；</li>
 *   <li>分析作物必持 {@code cropsnh:plantLens}，除草必持铲子，施肥/除草剂/治病真实消耗对应物品与耐久。</li>
 * </ul>
 */
final class CropsNHActionTask extends InReachTask<CropsNHActionTaskRecord, CropsNHApi.ActionResult> {

    private Interaction interaction;
    private String toolUsed = "";
    private int appliedCount;
    private int beforeFertilizer;
    private int beforeWeedEx;
    private boolean beforeSick;
    private boolean initializedApply;
    private CropsNHApi.ActionResult result;
    private String successMsg = "done";

    CropsNHActionTask(NumenPlayer player, CropsNHActionTaskRecord record) {
        super(player, record);
    }

    @Override
    protected List<Precondition> preconditions() {
        return switch (r.kind) {
            case PLACE_STICKS -> List.of(() -> {
                WorldServer world = player.getServerForPlayer();
                TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
                if (te instanceof TileEntityCropSticks cropTe) {
                    if (cropTe.isCrossCrop() == r.cross && !cropTe.hasCrop()) {
                        return null;
                    }
                    if (r.cross && cropTe.canUpgrade()) {
                        return hasEnoughSticks(1) ? null
                            : new Precondition.Failure("you do not carry cropsnh:cropSticks", FailureType.NO_MATERIAL);
                    }
                    return null;
                }
                int need = r.cross ? 2 : 1;
                return hasEnoughSticks(need) ? null
                    : new Precondition.Failure("need " + need + " cropsnh:cropSticks in inventory", FailureType.NO_MATERIAL);
            });
            case PLANT -> List.of(() -> resolveSeedSlot() >= 0 ? null
                : new Precondition.Failure(
                    r.wantedCrop != null
                        ? "no matching analyzed seed (or alternate seed) for " + r.wantedCrop.getId()
                            + " in inventory (unanalyzed generic seeds are skipped to avoid peeking)"
                        : "no matching seed in inventory",
                    FailureType.NO_MATERIAL));
            case SCAN_LENS -> List.of(() -> CropsNHLookups.findPlantLensSlot(player.inventory) >= 0 ? null
                : new Precondition.Failure("you do not carry cropsnh:plantLens", FailureType.NO_MATERIAL));
            case WEED -> List.of(() -> CropsNHLookups.findSpadeSlot(player.inventory) >= 0 ? null
                : new Precondition.Failure("you do not carry a CropsNH spade (cropsnh:reinforcedSpade or cropsnh:spade)", FailureType.NO_MATERIAL));
            case APPLY -> List.of(() -> findApplySlot() >= 0 ? null
                : new Precondition.Failure(missingApplyMaterialMsg(), FailureType.NO_MATERIAL));
            case HARVEST, UPROOT -> List.of();
        };
    }

    private boolean hasEnoughSticks(int need) {
        return player.theItemInWorldManager.isCreative()
            ? CropsNHLookups.findCropSticksSlot(player.inventory, 1) >= 0
            : CropsNHLookups.countCropSticks(player.inventory) >= need;
    }

    private int resolveSeedSlot() {
        return CropsNHLookups.findSeedSlot(
            player.inventory,
            r.seedSlot,
            r.itemFilter,
            r.wantedCrop,
            r.unanalyzedOnly,
            r.prefer);
    }

    private int findApplySlot() {
        return switch (r.applyKind) {
            case "fertilizer" -> CropsNHLookups.findFertilizerSlot(player.inventory, r.itemFilter);
            case "weed_ex" -> CropsNHLookups.findWeedExSlot(player.inventory);
            case "cure" -> CropsNHLookups.findPlantCureSlot(player.inventory);
            default -> -1;
        };
    }

    private String missingApplyMaterialMsg() {
        return switch (r.applyKind) {
            case "fertilizer" -> "no compatible fertilizer in inventory";
            case "weed_ex" -> "you do not carry cropsnh:weedEX";
            case "cure" -> "you do not carry cropsnh:plantCure";
            default -> "missing required item";
        };
    }

    @Override
    protected Arrival approach() {
        WorldServer world = player.getServerForPlayer();
        if (r.kind == ActionKind.PLACE_STICKS && !(world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof TileEntityCropSticks)) {
            return Arrival.use(r.pos.below());
        }
        return Arrival.use(r.pos);
    }

    @Override
    protected boolean reached() {
        guardTrample();
        if (interaction != null) {
            return true;
        }
        WorldServer world = player.getServerForPlayer();
        if (r.kind == ActionKind.PLACE_STICKS && !(world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z()) instanceof TileEntityCropSticks)) {
            return bodySettled() && player.mouse().reaches(r.pos.below());
        }
        return bodySettled() && player.mouse().reaches(r.pos);
    }

    private void guardTrample() {
        if (!player.isSprinting()) {
            return;
        }
        WorldServer world = player.getServerForPlayer();
        int px = (int) Math.floor(player.posX);
        int py = (int) Math.floor(player.posY);
        int pz = (int) Math.floor(player.posZ);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (world.getBlock(px + dx, py, pz + dz) == CropsNHBlocks.blockCropSticks) {
                    player.setSprinting(false);
                    return;
                }
            }
        }
    }

    @Override
    protected TaskState act() {
        guardTrample();
        return switch (r.kind) {
            case PLACE_STICKS -> actPlaceSticks();
            case PLANT -> actPlant();
            case SCAN_LENS -> actScanLens();
            case HARVEST -> actHarvest();
            case WEED -> actWeed();
            case UPROOT -> actUproot();
            case APPLY -> actApply();
        };
    }

    private TaskState actPlaceSticks() {
        WorldServer world = player.getServerForPlayer();
        if (interaction == null) {
            TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
            if (te instanceof TileEntityCropSticks cropTe) {
                if (cropTe.isCrossCrop() == r.cross && !cropTe.hasCrop()) {
                    result = new CropsNHApi.ActionResult(true, "", 0, List.of(), CropsNHLookups.snapshot(world, player, r.pos, cropTe));
                    successMsg = "crop sticks already placed at " + posText();
                    return TaskState.SUCCESS;
                }
                if (!r.cross || !cropTe.canUpgrade()) {
                    fail("cannot place " + (r.cross ? "cross " : "") + "crop sticks at " + posText()
                        + " (crop present or already cross sticks; use cropsnh.uproot first)", FailureType.NOT_KEPT);
                    return TaskState.FAILED;
                }
                int slot = CropsNHLookups.findCropSticksSlot(player.inventory, 1);
                if (slot < 0) {
                    fail("you do not carry cropsnh:cropSticks", FailureType.NO_MATERIAL);
                    return TaskState.FAILED;
                }
                if (!holdSlot(slot, "cropsnh:cropSticks")) {
                    return TaskState.FAILED;
                }
                return beginUseBlock(world, r.pos, false, false);
            }

            Block current = world.getBlock(r.pos.x(), r.pos.y(), r.pos.z());
            if (!CropsNHUtils.isAirBlock(current)) {
                fail("position " + posText() + " is occupied by " + McRegistries.blockId(current), FailureType.NOT_KEPT);
                return TaskState.FAILED;
            }
            Block soil = world.getBlock(r.pos.x(), r.pos.y() - 1, r.pos.z());
            int soilMeta = world.getBlockMetadata(r.pos.x(), r.pos.y() - 1, r.pos.z());
            if (!SoilRegistry.instance.isRegistered(soil, soilMeta)) {
                fail("block below " + posText() + " (" + CropsNHLookups.blockKeyWithMeta(world, r.pos.x(), r.pos.y() - 1, r.pos.z())
                    + ") is not valid CropsNH soil", FailureType.NOT_KEPT);
                return TaskState.FAILED;
            }
            int need = r.cross ? 2 : 1;
            if (!hasEnoughSticks(need)) {
                fail("need " + need + " cropsnh:cropSticks in inventory", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            int slot = CropsNHLookups.findCropSticksSlot(player.inventory, player.theItemInWorldManager.isCreative() ? 1 : need);
            if (slot < 0 || !holdSlot(slot, "cropsnh:cropSticks")) {
                return TaskState.FAILED;
            }
            BlockPos below = r.pos.below();
            BlockHit hit = BlockHit.hit(below, Direction.UP, new Vec3d(below.x() + 0.5, below.y() + 1.0, below.z() + 0.5));
            return beginUseHit(world, hit, false, r.cross);
        }

        return switch (interaction.tick()) {
            case RUNNING -> TaskState.RUNNING;
            case FAILED -> {
                fail(interaction.failReason(), interaction.failType());
                yield TaskState.FAILED;
            }
            case DONE -> {
                // ItemCropSticks.placeBlockAt 故意返回 false，以世界状态复检成败
                TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
                if (!(te instanceof TileEntityCropSticks cropTe) || cropTe.isCrossCrop() != r.cross) {
                    fail("failed to place " + (r.cross ? "cross " : "") + "crop sticks at " + posText(), FailureType.NOT_KEPT);
                    yield TaskState.FAILED;
                }
                result = new CropsNHApi.ActionResult(true, toolUsed, 1, List.of(), CropsNHLookups.snapshot(world, player, r.pos, cropTe));
                successMsg = "placed " + (r.cross ? "cross " : "") + "crop sticks at " + posText();
                yield TaskState.SUCCESS;
            }
        };
    }

    private TaskState actPlant() {
        WorldServer world = player.getServerForPlayer();
        TileEntityCropSticks cropTe = cropTile(world);
        if (cropTe == null) {
            return TaskState.FAILED;
        }
        if (interaction == null) {
            if (!cropTe.canPlantSeed()) {
                fail("cannot plant at " + posText() + ": crop sticks must be empty single sticks (not cross sticks or occupied)",
                    FailureType.NOT_KEPT);
                return TaskState.FAILED;
            }
            int slot = resolveSeedSlot();
            if (slot < 0) {
                fail("no matching seed in inventory", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            ItemStack candidate = player.inventory.mainInventory[slot];
            ISeedData seedData = CropsNHUtils.getSeedData(candidate, true, false);
            if (seedData == null) {
                fail("selected slot does not hold a valid CropsNH seed", FailureType.UNKNOWN);
                return TaskState.FAILED;
            }
            if (!cropTe.isValidSoilForCrop(seedData.getCrop())) {
                boolean isUnanalyzedGeneric = candidate.getItem() instanceof ItemGenericSeed && !seedData.getStats().isAnalyzed();
                fail(isUnanalyzedGeneric
                    ? "wrong soil for this unanalyzed seed"
                    : "wrong soil for " + seedData.getCrop().getId() + " at " + posText(),
                    FailureType.NOT_KEPT);
                return TaskState.FAILED;
            }
            if (!holdSlot(slot, "seed")) {
                return TaskState.FAILED;
            }
            return beginUseBlock(world, r.pos, false, false);
        }

        return switch (interaction.tick()) {
            case RUNNING -> TaskState.RUNNING;
            case FAILED -> {
                fail(interaction.failReason(), interaction.failType());
                yield TaskState.FAILED;
            }
            case DONE -> {
                TileEntityCropSticks live = cropTile(world);
                if (live == null) {
                    yield TaskState.FAILED;
                }
                if (!live.hasCrop()) {
                    fail("planting did not take effect at " + posText() + " (check soil and sticks)", FailureType.NOT_KEPT);
                    yield TaskState.FAILED;
                }
                result = new CropsNHApi.ActionResult(interaction.accepted(), toolUsed, 1, List.of(), CropsNHLookups.snapshot(world, player, r.pos, live));
                successMsg = "planted seed at " + posText();
                yield TaskState.SUCCESS;
            }
        };
    }

    private TaskState actScanLens() {
        WorldServer world = player.getServerForPlayer();
        TileEntityCropSticks cropTe = cropTile(world);
        if (cropTe == null) {
            return TaskState.FAILED;
        }
        if (interaction == null) {
            int lensSlot = CropsNHLookups.findPlantLensSlot(player.inventory);
            if (lensSlot < 0) {
                fail("you do not carry cropsnh:plantLens", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            if (!holdSlot(lensSlot, "cropsnh:plantLens")) {
                return TaskState.FAILED;
            }
            return beginUseBlock(world, r.pos, false, false);
        }

        Interaction.Status[] holder = new Interaction.Status[1];
        player.fakeClient().runWithSuppressedChat(() -> holder[0] = interaction.tick());
        return switch (holder[0]) {
            case RUNNING -> TaskState.RUNNING;
            case FAILED -> {
                fail(interaction.failReason(), interaction.failType());
                yield TaskState.FAILED;
            }
            case DONE -> {
                TileEntityCropSticks live = cropTile(world);
                if (live == null) {
                    yield TaskState.FAILED;
                }
                List<IChatComponent> rawLines = new ArrayList<>();
                live.getPlantLensStatus(rawLines);
                List<String> lines = new ArrayList<>(rawLines.size());
                for (IChatComponent comp : rawLines) {
                    if (comp != null) {
                        String text = CropsNHLookups.stripFormatting(comp.getUnformattedText());
                        if (!text.isEmpty()) {
                            lines.add(text);
                        }
                    }
                }
                result = new CropsNHApi.ActionResult(interaction.accepted(), toolUsed, 1, lines, CropsNHLookups.snapshot(world, player, r.pos, live));
                successMsg = "scanned crop sticks with plant lens at " + posText();
                yield TaskState.SUCCESS;
            }
        };
    }

    private TaskState actHarvest() {
        WorldServer world = player.getServerForPlayer();
        TileEntityCropSticks cropTe = cropTile(world);
        if (cropTe == null) {
            return TaskState.FAILED;
        }
        if (interaction == null) {
            if (!cropTe.hasCrop() || cropTe.hasWeed()) {
                fail("no harvestable crop at " + posText(), FailureType.NOT_KEPT);
                return TaskState.FAILED;
            }
            if (!cropTe.isMature()) {
                fail("crop at " + posText() + " is not mature yet", FailureType.NOT_KEPT);
                return TaskState.FAILED;
            }
            int spadeSlot = r.useSpade ? CropsNHLookups.findSpadeSlot(player.inventory) : -1;
            if (spadeSlot >= 0) {
                if (!holdSlot(spadeSlot, "spade")) {
                    return TaskState.FAILED;
                }
            } else {
                // 避免手持肥料/作物架/透镜/种子误拦截右键收获
                if (CropsNHLookups.isRightClickInterceptItem(player.getHeldItem())) {
                    player.hotbar().hold(-1);
                }
                toolUsed = player.getHeldItem() == null ? "hand" : McRegistries.itemKeyAlwaysMeta(player.getHeldItem());
            }
            boolean canSeedWithSpade = spadeSlot >= 0 && cropTe.areGrowthRequirementsMet();
            if (!cropTe.canHarvest() && !canSeedWithSpade) {
                fail("crop at " + posText() + " cannot be harvested right now (check growth requirements)", FailureType.NOT_KEPT);
                return TaskState.FAILED;
            }
            return beginUseBlock(world, r.pos, false, false);
        }

        return switch (interaction.tick()) {
            case RUNNING -> TaskState.RUNNING;
            case FAILED -> {
                fail(interaction.failReason(), interaction.failType());
                yield TaskState.FAILED;
            }
            case DONE -> {
                TileEntityCropSticks live = cropTile(world);
                if (live == null) {
                    yield TaskState.FAILED;
                }
                result = new CropsNHApi.ActionResult(interaction.accepted(), toolUsed, 1, List.of(), CropsNHLookups.snapshot(world, player, r.pos, live));
                successMsg = "harvested crop at " + posText() + " using " + toolUsed;
                yield TaskState.SUCCESS;
            }
        };
    }

    private TaskState actWeed() {
        WorldServer world = player.getServerForPlayer();
        TileEntityCropSticks cropTe = cropTile(world);
        if (cropTe == null) {
            return TaskState.FAILED;
        }
        if (interaction == null) {
            if (!cropTe.hasWeed()) {
                result = new CropsNHApi.ActionResult(true, "", 0, List.of(), CropsNHLookups.snapshot(world, player, r.pos, cropTe));
                successMsg = "no weeds at " + posText();
                return TaskState.SUCCESS;
            }
            int spadeSlot = CropsNHLookups.findSpadeSlot(player.inventory);
            if (spadeSlot < 0) {
                fail("you do not carry a CropsNH spade (cropsnh:reinforcedSpade or cropsnh:spade)", FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            if (!holdSlot(spadeSlot, "spade")) {
                return TaskState.FAILED;
            }
            return beginUseBlock(world, r.pos, false, false);
        }

        return switch (interaction.tick()) {
            case RUNNING -> TaskState.RUNNING;
            case FAILED -> {
                fail(interaction.failReason(), interaction.failType());
                yield TaskState.FAILED;
            }
            case DONE -> {
                TileEntityCropSticks live = cropTile(world);
                if (live == null) {
                    yield TaskState.FAILED;
                }
                if (live.hasWeed()) {
                    fail("weeds were not removed at " + posText(), FailureType.NOT_KEPT);
                    yield TaskState.FAILED;
                }
                result = new CropsNHApi.ActionResult(interaction.accepted(), toolUsed, 1, List.of(), CropsNHLookups.snapshot(world, player, r.pos, live));
                successMsg = "cleared weeds at " + posText();
                yield TaskState.SUCCESS;
            }
        };
    }

    private TaskState actUproot() {
        WorldServer world = player.getServerForPlayer();
        TileEntityCropSticks cropTe = cropTile(world);
        if (cropTe == null) {
            return TaskState.FAILED;
        }
        if (!cropTe.hasCrop() && !cropTe.isCrossCrop()) {
            result = new CropsNHApi.ActionResult(true, "", 0, List.of(), CropsNHLookups.snapshot(world, player, r.pos, cropTe));
            successMsg = "crop sticks already empty at " + posText();
            return TaskState.SUCCESS;
        }
        int spadeSlot = CropsNHLookups.findSpadeSlot(player.inventory);
        if (cropTe.hasWeed() && spadeSlot < 0) {
            fail("weeds must be cleared with a CropsNH spade (cropsnh:reinforcedSpade or cropsnh:spade)", FailureType.NO_MATERIAL);
            return TaskState.FAILED;
        }
        if ((r.useSpade || cropTe.hasWeed()) && spadeSlot >= 0) {
            if (!holdSlot(spadeSlot, "spade")) {
                return TaskState.FAILED;
            }
        } else {
            if (CropsNHLookups.isRightClickInterceptItem(player.getHeldItem())) {
                player.hotbar().hold(-1);
            }
            toolUsed = player.getHeldItem() == null ? "hand" : McRegistries.itemKeyAlwaysMeta(player.getHeldItem());
        }

        BlockState17 state = BlockState17.of(world, r.pos);
        TaskState permState = checkPermits(List.of(Action.useBlock(r.pos, state), Action.breakBlock(r.pos, state)));
        if (permState != TaskState.SUCCESS) {
            return permState;
        }

        // 不走 Mouse.dig，防止创造模式/工具直接打碎整个 BlockCropSticks；精确调用左键逻辑保留单架
        player.controls().stop();
        player.look().at(r.pos.center());
        player.swingItem();
        CropsNHBlocks.blockCropSticks.onBlockClicked(world, r.pos.x(), r.pos.y(), r.pos.z(), player);

        TileEntityCropSticks live = cropTile(world);
        if (live == null) {
            return TaskState.FAILED;
        }
        result = new CropsNHApi.ActionResult(true, toolUsed, 1, List.of(), CropsNHLookups.snapshot(world, player, r.pos, live));
        successMsg = "uprooted at " + posText() + " (sticks preserved)";
        return TaskState.SUCCESS;
    }

    private TaskState actApply() {
        WorldServer world = player.getServerForPlayer();
        TileEntityCropSticks cropTe = cropTile(world);
        if (cropTe == null) {
            return TaskState.FAILED;
        }
        if (!initializedApply) {
            initializedApply = true;
            if ("cure".equals(r.applyKind) && !cropTe.isSick()) {
                result = new CropsNHApi.ActionResult(true, "", 0, List.of(), CropsNHLookups.snapshot(world, player, r.pos, cropTe));
                successMsg = "crop is not sick at " + posText();
                return TaskState.SUCCESS;
            }
            if ("fertilizer".equals(r.applyKind) && cropTe.getFertilizerStorage() > 90) {
                result = new CropsNHApi.ActionResult(true, "", 0, List.of(), CropsNHLookups.snapshot(world, player, r.pos, cropTe));
                successMsg = "fertilizer already near full at " + posText();
                return TaskState.SUCCESS;
            }
            if ("weed_ex".equals(r.applyKind) && cropTe.getWeedExStorage() > 90) {
                result = new CropsNHApi.ActionResult(true, "", 0, List.of(), CropsNHLookups.snapshot(world, player, r.pos, cropTe));
                successMsg = "weed_ex already near full at " + posText();
                return TaskState.SUCCESS;
            }
        }

        if (interaction == null) {
            if (appliedCount >= r.times) {
                result = new CropsNHApi.ActionResult(true, toolUsed, appliedCount, List.of(), CropsNHLookups.snapshot(world, player, r.pos, cropTe));
                successMsg = "applied " + r.applyKind + " x" + appliedCount + " at " + posText();
                return TaskState.SUCCESS;
            }
            int slot = findApplySlot();
            if (slot < 0) {
                if (appliedCount > 0) {
                    result = new CropsNHApi.ActionResult(true, toolUsed, appliedCount, List.of(), CropsNHLookups.snapshot(world, player, r.pos, cropTe));
                    successMsg = "applied " + r.applyKind + " x" + appliedCount + " (ran out of material)";
                    return TaskState.SUCCESS;
                }
                fail(missingApplyMaterialMsg(), FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            if (!holdSlot(slot, r.applyKind)) {
                return TaskState.FAILED;
            }
            beforeFertilizer = cropTe.getFertilizerStorage();
            beforeWeedEx = cropTe.getWeedExStorage();
            beforeSick = cropTe.isSick();
            return beginUseBlock(world, r.pos, false, false);
        }

        return switch (interaction.tick()) {
            case RUNNING -> TaskState.RUNNING;
            case FAILED -> {
                fail(interaction.failReason(), interaction.failType());
                yield TaskState.FAILED;
            }
            case DONE -> {
                interaction.stop();
                interaction = null;
                TileEntityCropSticks live = cropTile(world);
                if (live == null) {
                    yield TaskState.FAILED;
                }
                boolean changed = switch (r.applyKind) {
                    case "fertilizer" -> live.getFertilizerStorage() > beforeFertilizer;
                    case "weed_ex" -> live.getWeedExStorage() > beforeWeedEx;
                    case "cure" -> beforeSick && !live.isSick();
                    default -> false;
                };
                if (!changed) {
                    result = new CropsNHApi.ActionResult(appliedCount > 0, toolUsed, appliedCount, List.of(),
                        CropsNHLookups.snapshot(world, player, r.pos, live));
                    successMsg = appliedCount > 0
                        ? "applied " + r.applyKind + " x" + appliedCount + " at " + posText() + " (now full or cured)"
                        : r.applyKind + " had no effect at " + posText();
                    yield TaskState.SUCCESS;
                }
                appliedCount++;
                boolean stopEarly = ("cure".equals(r.applyKind))
                    || appliedCount >= r.times
                    || ("fertilizer".equals(r.applyKind) && live.getFertilizerStorage() > 90)
                    || ("weed_ex".equals(r.applyKind) && live.getWeedExStorage() > 90);
                if (stopEarly) {
                    result = new CropsNHApi.ActionResult(true, toolUsed, appliedCount, List.of(),
                        CropsNHLookups.snapshot(world, player, r.pos, live));
                    successMsg = "applied " + r.applyKind + " x" + appliedCount + " at " + posText();
                    yield TaskState.SUCCESS;
                }
                yield TaskState.RUNNING;
            }
        };
    }

    private TaskState beginUseBlock(WorldServer world, BlockPos pos, boolean itemFallthrough, boolean sneak) {
        Direction face = Faces.toward(world, NumenPlayer.eyePosition(player), pos);
        if (face == null) {
            face = Direction.UP;
        }
        BlockHit hit = BlockHit.hit(pos, face, Faces.point(world, pos, face));
        return beginUseHit(world, hit, itemFallthrough, sneak);
    }

    private TaskState beginUseHit(WorldServer world, BlockHit hit, boolean itemFallthrough, boolean sneak) {
        player.look().at(hit.location());
        List<Action> proposed = new ArrayList<>();
        proposed.add(Action.useBlock(hit.pos(), BlockState17.of(world, hit.pos())));
        ItemStack held = player.getHeldItem();
        if (!Stacks.isEmpty(held)) {
            proposed.add(Action.useItem(held.getItem()));
        }
        TaskState perm = checkPermits(proposed);
        if (perm != TaskState.SUCCESS) {
            return perm;
        }
        interaction = Interaction.forBlockHit(player, hit, Interaction.Button.USE, 0, itemFallthrough, sneak);
        return TaskState.RUNNING;
    }

    private TaskState checkPermits(List<Action> proposed) {
        List<Permit> permits = gate().permitAll(proposed);
        for (int i = 0; i < permits.size(); i++) {
            if (permits.get(i).state() == PermitState.REFUSED) {
                fail("cannot " + proposed.get(i).describe() + ": " + permits.get(i).refusal(), FailureType.REFUSED);
                return TaskState.FAILED;
            }
        }
        if (permits.stream().anyMatch(p -> p.state() == PermitState.WAITING)) {
            player.controls().stop();
            return TaskState.RUNNING;
        }
        return TaskState.SUCCESS;
    }

    private boolean holdSlot(int slot, String label) {
        player.hotbar().hold(slot);
        ItemStack held = player.getHeldItem();
        if (Stacks.isEmpty(held)) {
            fail("failed to hold " + label, FailureType.NO_MATERIAL);
            return false;
        }
        toolUsed = McRegistries.itemKeyAlwaysMeta(held);
        return true;
    }

    private TileEntityCropSticks cropTile(WorldServer world) {
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        if (!(te instanceof TileEntityCropSticks cropTe)) {
            fail("no CropsNH crop sticks at " + posText(), FailureType.TARGET_LOST);
            return null;
        }
        return cropTe;
    }

    private String posText() {
        return r.pos.x() + "," + r.pos.y() + "," + r.pos.z();
    }

    @Override
    protected void closeBooks() {
        if (interaction != null && interaction.opened() && player.openContainer != player.inventoryContainer) {
            player.closeContainer();
        }
    }

    @Override
    protected void cleanup() {
        if (interaction != null) {
            interaction.stop();
        }
        super.cleanup();
    }

    @Override
    protected CropsNHApi.ActionResult value() {
        return result;
    }

    @Override
    protected String successMessage() {
        return successMsg;
    }

    @Override
    protected String timeoutMessage() {
        return "timed out during " + r.kind.name().toLowerCase() + " at " + posText();
    }

    @Override
    protected String cancelledMessage() {
        return r.getToolName() + " interrupted";
    }
}
