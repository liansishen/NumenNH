package com.liansishen.numen.plugins.gregtech;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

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
import com.liansishen.numen.plugins.minecraft.FailureType;
import com.liansishen.numen.plugins.minecraft.act.Interaction;
import com.liansishen.numen.plugins.minecraft.task.base.InReachTask;
import com.liansishen.numen.plugins.minecraft.task.base.Precondition;
import com.liansishen.numen.plugins.minecraft.task.move.Arrival;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTUtility;
import gregtech.common.covers.Cover;

/**
 * 走近 GT 机器/管道，手持匹配 GT 工具，精确计算 GT 九宫格点击坐标并执行真实右键交互。
 */
final class GregTechToolTask extends InReachTask<GregTechToolTaskRecord, GregTechApi.ToolActionResult> {

    private static final float[] GRID_SAMPLES = { 0.5f, 0.1f, 0.9f };

    private Interaction interaction;
    private Direction resolvedClickFace;
    private Direction resolvedTargetSide;
    private String toolUsed = "";
    private GregTechApi.ToolActionResult result;
    private String successMsg = "done";

    GregTechToolTask(NumenPlayer player, GregTechToolTaskRecord record) {
        super(player, record);
    }

    @Override
    protected List<Precondition> preconditions() {
        return List.of(() -> player.hotbar().count(r.toolWhich) > 0 ? null
            : new Precondition.Failure("you do not carry " + r.toolLabel, FailureType.NO_MATERIAL));
    }

    @Override
    protected Arrival approach() {
        return Arrival.use(r.pos);
    }

    @Override
    protected boolean reached() {
        if (interaction != null) {
            return true;
        }
        return bodySettled() && player.mouse().reaches(r.pos);
    }

    @Override
    protected TaskState act() {
        if (interaction == null) {
            WorldServer world = player.getServerForPlayer();
            player.hotbar().grip(r.toolWhich);
            ItemStack held = player.getHeldItem();
            if (Stacks.isEmpty(held)) {
                fail("failed to hold " + r.toolLabel, FailureType.NO_MATERIAL);
                return TaskState.FAILED;
            }
            toolUsed = McRegistries.itemKeyAlwaysMeta(held);

            TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
            IGregTechTileEntity gtTe = te instanceof IGregTechTileEntity g && g.canAccessData() ? g : null;
            IMetaTileEntity mte = gtTe != null ? gtTe.getMetaTileEntity() : null;

            resolvedClickFace = chooseClickFace(world, gtTe, mte);
            resolvedTargetSide = r.targetSide != null ? r.targetSide : resolvedClickFace;
            BlockHit hit = computeGridHit(r.pos, resolvedClickFace, resolvedTargetSide);
            player.look().at(hit.location());

            List<Action> proposed = new ArrayList<>();
            proposed.add(Action.useBlock(r.pos, BlockState17.of(world, r.pos)));
            proposed.add(Action.useItem(held.getItem()));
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
            interaction = Interaction.forBlockHit(player, hit, Interaction.Button.USE, 0, false, r.sneak);
        }

        return switch (interaction.tick()) {
            case DONE -> {
                result = snapshot(interaction.accepted());
                successMsg = "used " + r.toolLabel + " on " + r.pos.x() + "," + r.pos.y() + "," + r.pos.z()
                    + " (click=" + resolvedClickFace.getName() + ", side=" + resolvedTargetSide.getName()
                    + (r.sneak ? ", sneak" : "") + ", accepted=" + interaction.accepted() + ")";
                yield TaskState.SUCCESS;
            }
            case FAILED -> {
                fail(interaction.failReason(), interaction.failType());
                yield TaskState.FAILED;
            }
            case RUNNING -> TaskState.RUNNING;
        };
    }

    private Direction chooseClickFace(WorldServer world, IGregTechTileEntity gtTe, IMetaTileEntity mte) {
        if (r.clickFace != null) {
            return r.clickFace;
        }
        if (r.screwdriverAutoFace && mte instanceof MTEBasicMachine bm && gtTe != null) {
            Direction outFace = Direction.fromForge(gtTe.getFrontFacing());
            if (outFace != null) {
                return outFace;
            }
            Direction mainFace = Direction.fromForge(bm.mMainFacing);
            if (mainFace != null) {
                return mainFace;
            }
        }
        Direction toward = Faces.toward(world, NumenPlayer.eyePosition(player), r.pos);
        return toward != null ? toward : Direction.NORTH;
    }

    private static BlockHit computeGridHit(BlockPos pos, Direction clickFace, Direction targetSide) {
        ForgeDirection clickForge = clickFace.toForge();
        ForgeDirection targetForge = targetSide.toForge();
        float fx = 0.5f;
        float fy = 0.5f;
        float fz = 0.5f;
        if (clickFace == Direction.UP || clickFace == Direction.DOWN) {
            fy = clickFace == Direction.UP ? 0.99f : 0.01f;
            outer:
            for (float x : GRID_SAMPLES) {
                for (float z : GRID_SAMPLES) {
                    if (GTUtility.determineWrenchingSide(clickForge, x, fy, z) == targetForge) {
                        fx = x;
                        fz = z;
                        break outer;
                    }
                }
            }
        } else if (clickFace == Direction.NORTH || clickFace == Direction.SOUTH) {
            fz = clickFace == Direction.SOUTH ? 0.99f : 0.01f;
            outer:
            for (float x : GRID_SAMPLES) {
                for (float y : GRID_SAMPLES) {
                    if (GTUtility.determineWrenchingSide(clickForge, x, y, fz) == targetForge) {
                        fx = x;
                        fy = y;
                        break outer;
                    }
                }
            }
        } else {
            fx = clickFace == Direction.EAST ? 0.99f : 0.01f;
            outer:
            for (float y : GRID_SAMPLES) {
                for (float z : GRID_SAMPLES) {
                    if (GTUtility.determineWrenchingSide(clickForge, fx, y, z) == targetForge) {
                        fy = y;
                        fz = z;
                        break outer;
                    }
                }
            }
        }
        return BlockHit.hit(pos, clickFace, new Vec3d(pos.x() + fx, pos.y() + fy, pos.z() + fz));
    }

    private GregTechApi.ToolActionResult snapshot(boolean accepted) {
        WorldServer world = player.getServerForPlayer();
        TileEntity te = world.getTileEntity(r.pos.x(), r.pos.y(), r.pos.z());
        String frontFacing = null;
        String outputFacing = null;
        Boolean allowInputFromOut = null;
        Boolean disableFilter = null;
        Boolean allowedToWork = null;
        Boolean muffled = null;
        List<String> connections = List.of();
        Map<String, String> covers = new LinkedHashMap<>();

        if (te instanceof IGregTechTileEntity gtTe && gtTe.canAccessData()) {
            IMetaTileEntity mte = gtTe.getMetaTileEntity();
            frontFacing = GregTechDescribers.frontFacing(gtTe, mte);
            outputFacing = GregTechDescribers.outputFacing(gtTe, mte);
            allowedToWork = gtTe.isAllowedToWork();
            muffled = gtTe.isMuffled();
            connections = GregTechDescribers.pipeConnections(mte);
            if (mte instanceof MTEBasicMachine bm) {
                allowInputFromOut = bm.mAllowInputFromOutputSide;
                disableFilter = bm.mDisableFilter;
            }
            for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
                if (gtTe.hasCoverAtSide(side)) {
                    Cover cover = gtTe.getCoverAtSide(side);
                    if (cover != null) {
                        String desc = GregTechDescribers.stripFormatting(cover.getDescription());
                        if (desc.isEmpty()) {
                            ItemStack coverItem = cover.asItemStack();
                            desc = !Stacks.isEmpty(coverItem) ? GregTechDescribers.gtItemName(coverItem) : "cover";
                        }
                        covers.put(side.name().toLowerCase(Locale.ROOT), desc);
                    }
                }
            }
        }
        return new GregTechApi.ToolActionResult(
            accepted,
            toolUsed,
            resolvedClickFace.getName(),
            resolvedTargetSide.getName(),
            r.sneak,
            Optional.ofNullable(frontFacing),
            Optional.ofNullable(outputFacing),
            Optional.ofNullable(allowInputFromOut),
            Optional.ofNullable(disableFilter),
            Optional.ofNullable(allowedToWork),
            Optional.ofNullable(muffled),
            connections,
            covers);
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
    protected GregTechApi.ToolActionResult value() {
        return result;
    }

    @Override
    protected String successMessage() {
        return successMsg;
    }

    @Override
    protected String timeoutMessage() {
        return "timed out while using " + r.toolLabel + " at " + r.pos.x() + "," + r.pos.y() + "," + r.pos.z();
    }

    @Override
    protected String cancelledMessage() {
        return r.getToolName() + " interrupted";
    }
}
