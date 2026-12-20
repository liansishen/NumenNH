package com.liansishen.numen.plugins.minecraft.act;

import java.util.function.Consumer;

import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.BodyAction;
import com.liansishen.numen.api.entity.Mouse.Strike;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.permission.Verdict;
import com.liansishen.numen.plugins.minecraft.pathing.api.Snapshots;
import com.liansishen.numen.plugins.minecraft.pathing.plan.ToolChoice;

/**
 * 1.7.10 挖掘执行器：朝向目标、挑选最优工具、经 {@link NumenPlayer#mouse()} 执行挖掘。
 */
public final class BlockDigger {

    public static final String SERVER_REFUSED = "the server did not let this block be broken";

    private final NumenPlayer player;
    private Verdict refusal;

    public BlockDigger(NumenPlayer player) {
        this.player = player;
    }

    public Verdict refusal() {
        return this.refusal;
    }

    public enum DigResult {
        PROGRESSING,
        BROKE,
        OUT_OF_REACH,
        REFUSED
    }

    public DigResult digStep(BlockPos target, Consumer<BodyAction> told) {
        this.player.controls().stop();
        this.player.look().at(Vec3d.atCenterOf(target));
        if (!target.equals(this.player.mouse().pressing())) {
            WorldServer world = this.player.getServerForPlayer();
            new ToolChoice(Snapshots.of(this.player))
                .take(world, target, BlockState17.of(world, target), this.player.hotbar())
                .ifPresent(told);
        }
        return switch (this.player.mouse().dig(target)) {
            case Strike.Swinging ignored -> DigResult.PROGRESSING;
            case Strike.Missed ignored -> DigResult.OUT_OF_REACH;
            case Strike.Broke ignored -> DigResult.BROKE;
            case Strike.Refused refused -> {
                Verdict verdict = refused.reason() instanceof com.liansishen.numen.api.entity.Mouse.Refusal.Denied d
                    && d.verdict() instanceof Verdict v ? v
                    : refused.reason() instanceof com.liansishen.numen.api.entity.Mouse.Refusal.Asks a
                        && a.verdict() instanceof Verdict v ? v : null;
                this.refusal = verdict != null ? verdict : Verdict.deny(SERVER_REFUSED);
                yield DigResult.REFUSED;
            }
        };
    }

    public boolean stopSent() {
        return this.player.mouse().stopSent();
    }

    public void cancel() {
        this.player.mouse().release();
    }
}
