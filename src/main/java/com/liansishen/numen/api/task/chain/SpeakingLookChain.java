package com.liansishen.numen.api.task.chain;

import net.minecraft.entity.player.EntityPlayerMP;

import com.liansishen.numen.api.entity.CompanionSpeech;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.task.Task;
import com.liansishen.numen.api.task.TaskState;
import com.liansishen.numen.api.task.reflex.Reflex;

/**
 * 说话看人：说话状态且主人在近旁时停下面向他。
 */
public final class SpeakingLookChain implements Task, Reflex {

    private static final int LOOK_RANGE = 16;

    @Override
    public boolean canRun(NumenPlayer companion) {
        if (!CompanionSpeech.isSpeaking(companion.getUniqueID())) {
            return false;
        }
        EntityPlayerMP owner = companion.resolveOwnerPlayer();
        return owner != null && owner.worldObj == companion.worldObj
            && companion.getDistanceSqToEntity(owner) < (double) LOOK_RANGE * LOOK_RANGE;
    }

    @Override
    public TaskState tick(NumenPlayer companion) {
        EntityPlayerMP owner = companion.resolveOwnerPlayer();
        if (owner == null) {
            return TaskState.RUNNING;
        }
        companion.controls().stop();
        companion.look().at(NumenPlayer.eyePosition(owner));
        return TaskState.RUNNING;
    }

    @Override
    public void stop(NumenPlayer companion, StopReason why) {}

    @Override
    public String name() {
        return "speaking_look";
    }

    @Override
    public String id() {
        return name();
    }

    @Override
    public String describe() {
        return "you stop and face your owner while speaking";
    }
}
