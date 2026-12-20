package com.liansishen.numen.api.scene;

import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.sdk.EntityLabel;
import com.liansishen.numen.api.sdk.EntityRef;
import com.liansishen.numen.api.task.CompanionTickDispatcher;

public final class SceneService {

    private SceneService() {}

    public static SceneReply answer(MinecraftServer server, UUID companion, SceneRequest request) {
        NumenPlayer her = NumenPlayer.findByUuid(server, companion);
        if (her == null) {
            return new SceneReply.Refused(
                "you have no body in the world right now, so there is nothing around you to look at");
        }
        EntityPlayerMP owner = her.resolveOwnerPlayer();
        if (owner == null) {
            return new SceneReply.Refused(
                "your owner is not in the world, so the picture would have nobody to show it to");
        }
        WorldServer level = her.getServerForPlayer();

        Entity targetEntity = null;
        BlockPos targetCell = null;
        String what = "";
        SceneRequest.Target target = request.target().orElse(null);
        if (target instanceof SceneRequest.Target.Entity named) {
            what = named.label();
            EntityLabel.Match<Entity> found = EntityLabel.find(level, named.label());
            if (found instanceof EntityLabel.Match.Found<Entity> hit) {
                targetEntity = hit.entity();
            } else if (found instanceof EntityLabel.Match.None<Entity>) {
                return new SceneReply.Refused("no " + named.label() + " nearby");
            } else if (found instanceof EntityLabel.Match.Ambiguous<Entity> clash) {
                return new SceneReply.Refused(EntityRef.clashed(named.label(), clash.candidates()));
            }
        } else if (target instanceof SceneRequest.Target.Cell cell) {
            targetCell = new BlockPos(cell.x(), cell.y(), cell.z());
            what = cell.x() + " " + cell.y() + " " + cell.z();
            if (!level.getChunkProvider().chunkExists(targetCell.x() >> 4, targetCell.z() >> 4)) {
                return new SceneReply.Refused(
                    "the chunk of " + what + " is not loaded, so there is nothing to look at there");
            }
        }
        BlockPos looked = targetEntity != null ? BlockPos.of(targetEntity.posX, targetEntity.posY, targetEntity.posZ)
            : targetCell;

        BlockPos center = BlockPos.of(her.posX, her.posY, her.posZ);
        if (request.view() == SceneRequest.View.EYES) {
            int away = looked == null ? 0
                : Math.max(
                    Math.abs(looked.x() - center.x()),
                    Math.max(Math.abs(looked.y() - center.y()), Math.abs(looked.z() - center.z())));
            if (away > request.range()) {
                return new SceneReply.Refused(
                    what + " is " + away + " blocks away, beyond the range "
                        + request.range() + " around your eyes: raise range (at most " + SceneRequest.MAX_RANGE
                        + ") or use the behind or above view");
            }
        } else if (looked != null) {
            center = looked;
        }

        SceneReader.Box box = SceneReader.box(level, center, request.range()).orElse(null);
        if (box == null) {
            return new SceneReply.Refused(
                "y " + center.y() + " is outside the height of this world, so there is nothing to look at there");
        }
        Scene.Focus focus = targetEntity != null ? new Scene.Focus.OnEntity(targetEntity.getEntityId())
            : targetCell != null ? new Scene.Focus.OnCell(targetCell) : new Scene.Focus.None();
        long start = System.nanoTime();
        Scene scene = SceneReader.read(level, owner, her, box, center, focus);
        long read = System.nanoTime();
        String encoded = Scene.encode(scene);
        Constants.LOG.info(
            "[numen-scene] box {}x{}x{} for {}: reading {} ms, encoding {} ms, {} characters",
            scene.sizeX(),
            scene.sizeY(),
            scene.sizeZ(),
            her.getCommandSenderName(),
            (read - start) / 1_000_000,
            (System.nanoTime() - read) / 1_000_000,
            encoded.length());

        SceneReply reply = SceneReply.fitting(encoded);
        if (reply instanceof SceneReply.Delivered) {
            Vec3d at = targetEntity != null ? boxCenter(targetEntity.boundingBox)
                : targetCell != null ? Vec3d.ofCenter(targetCell) : null;
            CompanionTickDispatcher.glance(her, at);
        }
        return reply;
    }

    private static Vec3d boxCenter(AxisAlignedBB bb) {
        return new Vec3d((bb.minX + bb.maxX) * 0.5, (bb.minY + bb.maxY) * 0.5, (bb.minZ + bb.maxZ) * 0.5);
    }
}
