package com.liansishen.numen.plugins.minecraft.task.chain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLiving;

import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.sdk.EntityLabel;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.api.task.BodyHold;
import com.liansishen.numen.api.task.ReflexAccount;
import com.liansishen.numen.api.task.Task;
import com.liansishen.numen.api.task.TaskState;
import com.liansishen.numen.api.task.reflex.Reflex;
import com.liansishen.numen.plugins.minecraft.Constants;
import com.liansishen.numen.plugins.minecraft.combat.Danger;
import com.liansishen.numen.plugins.minecraft.task.combat.AttackCompanionTask;
import com.liansishen.numen.plugins.minecraft.task.combat.AttackTaskRecord;
import com.liansishen.numen.plugins.minecraft.task.combat.Fleeing;

/**
 * 敌对生物逼上来时身体自己应对的那一条本能（优先级 30）。
 */
public final class MobDefenseChain implements Task, Reflex {

    public static final String ID = "mob_defense";
    private static final long CALM_GRACE_TICKS = 40;
    private static final long NO_DEADLINE = 20L * 60L * 60L * 24L;

    private enum Mode { FIGHT, FLEE }

    private static final class Episode {
        Mode mode;
        final long began;
        long engagedAt;
        Task response;
        final Map<Integer, EntityLiving> seen = new LinkedHashMap<>();

        Episode(Mode mode, long now) {
            this.mode = mode;
            this.began = now;
            this.engagedAt = now;
        }
    }

    private Episode episode;
    private long scannedAt = Long.MIN_VALUE;
    private List<EntityLiving> after = List.of();
    private List<EntityLiving> dangers = List.of();

    public MobDefenseChain() {}

    @Override
    public boolean canRun(NumenPlayer companion) {
        long now = companion.getServerForPlayer().getTotalWorldTime();
        scan(companion, now);
        if (episode == null) {
            return HostileResponse.of(companion) != HostileResponse.NOTHING && !dangers.isEmpty();
        }
        if (!dangers.isEmpty() || episode.response != null) {
            episode.engagedAt = now;
        }
        if (now - episode.engagedAt >= CALM_GRACE_TICKS) {
            end(companion);
            return false;
        }
        return true;
    }

    @Override
    public TaskState tick(NumenPlayer companion) {
        long now = companion.getServerForPlayer().getTotalWorldTime();
        scan(companion, now);
        if (episode == null) {
            episode = new Episode(HostileResponse.of(companion) == HostileResponse.FLEE ? Mode.FLEE : Mode.FIGHT, now);
            Constants.LOG.info("[numen-defense] {} — {} hostile(s) after her", episode.mode, after.size());
        }
        after.forEach(mob -> episode.seen.putIfAbsent(mob.getEntityId(), mob));
        if (episode.response == null && !dangers.isEmpty()) {
            episode.response = begin(companion, episode.mode, now);
        }
        if (episode.response != null) {
            TaskState state = episode.response.tick(companion);
            if (state != TaskState.RUNNING) {
                if (episode.mode == Mode.FLEE && state == TaskState.FAILED) {
                    episode.mode = Mode.FIGHT;
                }
                episode.response.result(state);
                episode.response = null;
                companion.controls().releaseAll();
            }
        }
        return TaskState.RUNNING;
    }

    private static Task begin(NumenPlayer companion, Mode mode, long now) {
        if (mode == Mode.FLEE) {
            return new Fleeing();
        }
        AttackCompanionTask fight = new AttackCompanionTask(companion,
            new AttackTaskRecord(ID, "reflex-" + now, now + NO_DEADLINE, List.of(), true));
        fight.start(companion);
        return fight;
    }

    private void scan(NumenPlayer companion, long now) {
        if (scannedAt == now) {
            return;
        }
        scannedAt = now;
        after = Danger.after(companion, Danger.RADIUS);
        dangers = Danger.dangersAmong(companion, after);
    }

    private void end(NumenPlayer companion) {
        Episode done = episode;
        BodyHold held = holdOf(done);
        episode = null;
        if (done.response != null) {
            done.response.result(TaskState.CANCELLED);
        }
        companion.controls().releaseAll();
        account(companion, done, held);
    }

    private static void account(NumenPlayer companion, Episode done, BodyHold held) {
        boolean flee = done.mode == Mode.FLEE;
        String how = flee ? "ran from" : "fought";
        String icon = flee ? "right" : "sword";
        if (companion.isDead || companion.getHealth() <= 0.0f) {
            String killer = companion.killedBy();
            ReflexAccount.finished(companion, held, icon,
                Activity.of(flee ? "numen_minecraft.reflex.flee_died" : "numen_minecraft.reflex.fight_died", killer),
                "Your body " + how + " hostile mobs on its own and you were killed by " + killer + ".");
            return;
        }
        long hp = Math.round(companion.getHealth());
        long max = Math.round(companion.getMaxHealth());
        List<EntityLiving> down = done.seen.values().stream()
            .filter(mob -> (mob.isDead || mob.getHealth() <= 0.0f) && mob.func_94060_bK() == companion).toList();
        if (flee) {
            ReflexAccount.finished(companion, held, icon, Activity.of("numen_minecraft.reflex.fled", hp, max),
                "Your body ran from hostile mobs on its own and got away.");
        } else if (down.isEmpty()) {
            ReflexAccount.finished(companion, held, icon, Activity.of("numen_minecraft.reflex.fight_over", hp, max),
                "Your body fought hostile mobs on its own until they stopped coming at you; it killed none.");
        } else {
            ReflexAccount.finished(companion, held, icon,
                Activity.of("numen_minecraft.reflex.fight_won", kinds(down), hp, max),
                "Your body fought hostile mobs on its own and killed: "
                    + String.join(", ", down.stream().map(EntityLabel::shown).toList()) + ".");
        }
        Constants.LOG.info("[numen-defense] done after {} ticks, {} down",
            companion.getServerForPlayer().getTotalWorldTime() - done.began, down.size());
    }

    private static String kinds(List<EntityLiving> mobs) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (EntityLiving mob : mobs) {
            String name = EntityList.getEntityString(mob);
            counts.merge(name == null ? mob.getClass().getSimpleName() : "minecraft:" + name.toLowerCase(), 1, Integer::sum);
        }
        return counts.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining(", "));
    }

    private BodyHold holdOf(Episode e) {
        return e.mode == Mode.FLEE
            ? new BodyHold(ID, "Your body is running away from hostile mobs on its own.",
                Activity.of("numen_minecraft.activity.fleeing"), e.began)
            : new BodyHold(ID, "Your body is fighting hostile mobs on its own.",
                Activity.of("numen_minecraft.activity.fighting"), e.began);
    }

    @Override
    public BodyHold hold(NumenPlayer companion) {
        return episode == null ? null : holdOf(episode);
    }

    @Override
    public boolean dealingWith(NumenPlayer companion, Entity attacker) {
        return episode != null && episode.response != null && episode.response.dealingWith(companion, attacker);
    }

    @Override
    public void stop(NumenPlayer companion, StopReason why) {
        if (why == StopReason.BODY_GONE) {
            if (episode != null) {
                end(companion);
            }
            return;
        }
        if (episode != null && episode.response != null) {
            episode.response.stop(companion, why);
        }
    }

    @Override
    public String name() {
        return ID;
    }

    @Override
    public String id() {
        return name();
    }

    @Override
    public String describe() {
        return "when hostile mobs come at you, your body answers on its own the way the owner set it (fight back, do nothing, or run) "
            + "and reports afterwards";
    }
}
