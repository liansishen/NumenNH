package com.liansishen.numen.plugins.minecraft.task.locate;

import java.util.Locale;

import net.minecraft.world.ChunkPosition;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.sdk.CompassUtil;
import com.liansishen.numen.api.sdk.Place;
import com.liansishen.numen.api.task.TaskState;
import com.liansishen.numen.plugins.minecraft.FailureType;
import com.liansishen.numen.plugins.minecraft.nav.NavText;
import com.liansishen.numen.plugins.minecraft.task.base.AbstractCompanionTask;

/**
 * 1.7.10 结构定位任务：仅原生支持 {@code stronghold}（调用 {@code findClosestStructure}），其余返回 {@link FailureType#UNSUPPORTED}。
 */
public final class LocateStructureCompanionTask extends AbstractCompanionTask<LocateStructureTaskRecord, Located> {

    private BlockPos best;

    public LocateStructureCompanionTask(NumenPlayer player, LocateStructureTaskRecord record) {
        super(player, record);
    }

    @Override
    protected void onStart() {
        this.best = null;
        WorldServer sl = this.player.getServerForPlayer();
        if (sl == null) {
            fail("not on a server level", FailureType.UNKNOWN);
            return;
        }
        String raw = this.r.structure.trim().toLowerCase(Locale.ROOT);
        String name = raw.replace("#", "").replace("minecraft:", "");
        if ("stronghold".equals(name)) {
            int x = (int) Math.floor(this.player.posX);
            int y = (int) Math.floor(this.player.posY);
            int z = (int) Math.floor(this.player.posZ);
            ChunkPosition cp = sl.findClosestStructure("Stronghold", x, y, z);
            if (cp != null) {
                this.best = new BlockPos(cp.chunkPosX, cp.chunkPosY, cp.chunkPosZ);
            }
            return;
        }
        fail(
            "structure locator on 1.7.10 only supports minecraft:stronghold (not " + this.r.structure + ")",
            FailureType.UNSUPPORTED);
    }

    @Override
    protected TaskState onTick() {
        return TaskState.SUCCESS;
    }

    @Override
    protected void cleanup() {}

    @Override
    protected Located value() {
        String dim = McRegistries.dimensionKey(this.player.worldObj);
        BlockPos me = BlockPos.of(this.player.posX, this.player.posY, this.player.posZ);
        return this.best != null ? Located.at(this.best, me, dim) : Located.none(0, dim);
    }

    @Override
    protected String successMessage() {
        if (this.best != null) {
            BlockPos me = BlockPos.of(this.player.posX, this.player.posY, this.player.posZ);
            int dx = this.best.x() - me.x();
            int dz = this.best.z() - me.z();
            int dist = (int) Math.sqrt((double) dx * dx + (double) dz * dz);
            String dir = CompassUtil.compass(dx, dz);
            return "nearest " + this.r.structure + " at " + this.best.x() + "," + this.best.y() + "," + this.best.z()
                + " (" + dir + ", ~" + dist + " blocks). "
                + NavText.gotoCall(new Place(this.best.x(), null, this.best.z())) + " goes there.";
        }
        return "no " + this.r.structure + " found in " + McRegistries.dimensionKey(this.player.worldObj);
    }

    @Override
    protected String cancelledMessage() {
        return this.r.getToolName() + " interrupted";
    }
}
