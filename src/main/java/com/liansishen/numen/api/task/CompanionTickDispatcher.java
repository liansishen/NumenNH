package com.liansishen.numen.api.task;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.request.TaskReport;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.event.NumenEvents;
import com.liansishen.numen.api.permission.ConsentDesk;
import com.liansishen.numen.api.permission.PermissionFeed;
import com.liansishen.numen.api.platform.ServerLifecycle;
import com.liansishen.numen.api.program.ServerPrograms;
import com.liansishen.numen.api.sdk.Consents;

/**
 * Numen's server-tick driver of companion tasks (1.7.10 适配版).
 */
@com.liansishen.numen.api.Internal
public final class CompanionTickDispatcher {

    private static final Map<UUID, CompanionBrain> BRAINS = new HashMap<>();
    private static final Set<UUID> DUPLICATE_WARNED = new HashSet<>();
    private static final List<Consumer<MinecraftServer>> BEFORE_TICK = new CopyOnWriteArrayList<>();

    private static volatile Consumer<MinecraftServer> reconcilePendingHook = server -> {};
    private static volatile Consumer<MinecraftServer> respawnClicksHook = server -> {};
    private static volatile BiConsumer<NumenPlayer, Integer> stateWatchHook = (player, tick) -> {};
    private static volatile Consumer<NumenPlayer> wokeUpHook = player -> {};

    private static boolean heartbeatLogged;

    static {
        ServerLifecycle.onStopped(CompanionTickDispatcher::dropAll);
    }

    private CompanionTickDispatcher() {}

    /** 延迟接入 1.3B {@code Companions.reconcilePending}。 */
    public static void setReconcilePendingHook(Consumer<MinecraftServer> hook) {
        reconcilePendingHook = hook != null ? hook : server -> {};
    }

    /** 延迟接入 1.3B {@code Companions.answerRespawnClicks}。 */
    public static void setRespawnClicksHook(Consumer<MinecraftServer> hook) {
        respawnClicksHook = hook != null ? hook : server -> {};
    }

    /** 延迟接入 1.3B {@code CompanionStateWatch.tick}。 */
    public static void setStateWatchHook(BiConsumer<NumenPlayer, Integer> hook) {
        stateWatchHook = hook != null ? hook : (player, tick) -> {};
    }

    /** 延迟接入 1.3B {@code Companions.onWoke}。 */
    public static void setWokeUpHook(Consumer<NumenPlayer> hook) {
        wokeUpHook = hook != null ? hook : player -> {};
    }

    /** 延迟接入 1.3B {@code ServerSeats.task}。 */
    public static void setTaskReportSink(BiConsumer<UUID, TaskReport> sink) {
        CompanionBrain.setTaskReportSink(sink);
    }

    static void dropAll() {
        BRAINS.values().forEach(brain -> brain.preparing.drop());
        BRAINS.clear();
        DUPLICATE_WARNED.clear();
        heartbeatLogged = false;
    }

    private static CompanionBrain brainFor(UUID companionUuid) {
        return BRAINS.computeIfAbsent(companionUuid, k -> new CompanionBrain());
    }

    static TaskSlot syncSlotFor(UUID companionUuid) {
        return brainFor(companionUuid).sync;
    }

    static TaskSlot currentSlotFor(UUID companionUuid) {
        return brainFor(companionUuid).current;
    }

    static void assign(NumenPlayer companion, TaskRecord<?> record, Task runner) {
        brainFor(companion.getUniqueID()).assign(companion, record, runner);
    }

    static void prepare(NumenPlayer companion, Preparing.Call call) {
        brainFor(companion.getUniqueID()).preparing.begin(call);
    }

    public static void beforeTick(Consumer<MinecraftServer> hook) {
        BEFORE_TICK.add(hook);
    }

    public static void tick(MinecraftServer server) {
        BEFORE_TICK.forEach(hook -> hook.accept(server));
        if (!heartbeatLogged) {
            heartbeatLogged = true;
            Constants.LOG.info("[numen-task] scheduler heartbeat online (first server tick)");
        }
        reconcilePendingHook.accept(server);
        ServerPrograms.tick();
        respawnClicksHook.accept(server);
        Timers.tick(server);
        PermissionFeed.tick(server);
        int tickCount = server.getTickCounter();
        List<EntityPlayerMP> players = server.getConfigurationManager().playerEntityList;
        for (int i = 0; i < players.size(); i++) {
            EntityPlayerMP p = players.get(i);
            if (!(p instanceof NumenPlayer ap)) {
                continue;
            }
            ap.fakeClient().answer();
            stateWatchHook.accept(ap, tickCount);
            if (ap.pollWokeUp()) {
                wokeUpHook.accept(ap);
            }
            if (ap.pollGotHungry()) {
                NumenEvents.gotHungry(ap, ap.getFoodStats().getFoodLevel());
            }
            NumenPlayer.LeftBehind leftBehind = ap.pollInventoryFull();
            if (leftBehind != null) {
                NumenEvents.inventoryFull(ap, leftBehind);
            }
            NumenPlayer.OwnerHurt hurt = ap.pollOwnerHurt(tickCount);
            if (hurt != null) {
                NumenEvents.ownerHurt(ap, hurt.owner(), hurt.attacker(), hurt.hp(), hurt.maxHp(), hurt.urgent());
            }
            ap.vigil().poll(ap, tickCount);
            ConsentDesk.of(ap).tick();
            Consents.tick(ap);
            CompanionBrain brain = brainFor(ap.getUniqueID());
            if (!brain.boundTo(ap) && !brain.boundBodyGone()) {
                if (DUPLICATE_WARNED.add(ap.getUniqueID())) {
                    Constants.LOG.warn(
                        "[numen-task] {} has two bodies in the player list at once; ignoring the later one",
                        ap.getUniqueID());
                }
                continue;
            }
            if (!brain.boundTo(ap)) {
                Constants.LOG.warn(
                    "[numen-task] {} has a new body but the old brain is still there; discarded and rebuilt",
                    ap.getUniqueID());
                BRAINS.remove(ap.getUniqueID());
                brain = brainFor(ap.getUniqueID());
            }
            brain.tick(ap);
            CompanionBrain ticked = brain;
            NumenPlayer.CompanionHurt selfHurt = ap.pollCompanionHurt(
                tickCount,
                attacker -> ticked.dealingWith(ap, attacker));
            if (selfHurt != null) {
                NumenEvents.companionHurt(
                    ap,
                    selfHurt.attacker(),
                    selfHurt.amount(),
                    selfHurt.hp(),
                    selfHurt.maxHp(),
                    selfHurt.distance(),
                    selfHurt.bearing());
            }
        }
    }

    public static void clearActiveTask(NumenPlayer player) {
        CompanionBrain brain = BRAINS.get(player.getUniqueID());
        if (brain != null) {
            brain.dropActiveNoResult(player);
        }
        Consents.drop(player);
    }

    public static BodyHold holdOf(NumenPlayer player) {
        CompanionBrain brain = BRAINS.get(player.getUniqueID());
        return brain == null ? null : brain.hold(player);
    }

    public static void holderDied(NumenPlayer player) {
        CompanionBrain brain = BRAINS.get(player.getUniqueID());
        if (brain != null) {
            brain.holderDied(player);
        }
    }

    public static List<Entity> engagedBy(NumenPlayer player) {
        List<Entity> out = new ArrayList<>();
        CompanionBrain brain = BRAINS.get(player.getUniqueID());
        if (brain != null) {
            for (TaskRecord<?> record : new TaskRecord<?>[] { brain.current.record(), brain.sync.record() }) {
                Entity target = record == null ? null : record.engaged(player.getServerForPlayer());
                if (target != null) {
                    out.add(target);
                }
            }
        }
        if (player.ridingEntity != null) {
            out.add(player.ridingEntity);
        }
        return out;
    }

    public static void glance(NumenPlayer companion, Vec3d at) {
        CompanionBrain brain = BRAINS.get(companion.getUniqueID());
        if (brain != null) {
            brain.glance(companion, at);
        }
    }

    public static TaskRecord<?> currentTaskFor(UUID companionUuid) {
        CompanionBrain brain = BRAINS.get(companionUuid);
        return brain == null ? null : brain.current.record();
    }

    public static TaskRecord<?> taskOf(UUID companionUuid, String toolCallId) {
        CompanionBrain brain = BRAINS.get(companionUuid);
        return brain == null ? null : brain.recordOf(toolCallId);
    }

    public static TaskRecord<?> stopActive(NumenPlayer player, TaskRecord.StopCause cause) {
        CompanionBrain brain = BRAINS.get(player.getUniqueID());
        if (brain == null) {
            return null;
        }
        TaskRecord<?> target = brain.current.record();
        if (target == null) {
            return null;
        }
        brain.current.cancel(cause);
        return target;
    }

    static void cancelOfType(Class<? extends TaskRecord<?>> type) {
        for (CompanionBrain brain : BRAINS.values()) {
            for (TaskSlot slot : new TaskSlot[] { brain.current, brain.sync }) {
                if (type.isInstance(slot.record())) {
                    slot.cancel(TaskRecord.StopCause.PLUGIN_WITHDRAWN);
                }
            }
        }
    }

    public static void cancelFor(NumenPlayer player) {
        Consents.stop(player, TaskRecord.StopCause.OWNER);
        CompanionBrain brain = BRAINS.get(player.getUniqueID());
        if (brain == null) {
            return;
        }
        brain.preparing.withdraw(TaskRecord.StopCause.OWNER.words());
        brain.sync.cancel(TaskRecord.StopCause.OWNER);
        brain.current.cancel(TaskRecord.StopCause.OWNER);
    }

    public static void onCompanionRemoved(NumenPlayer player) {
        UUID id = player.getUniqueID();
        CompanionBrain brain = BRAINS.get(id);
        if (brain != null) {
            brain.finalizeActive(player);
        }
        Consents.stop(player, TaskRecord.StopCause.BODY_LEFT);
        ServerPrograms.stop(player);
        BRAINS.remove(id);
    }
}
