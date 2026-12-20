package com.liansishen.numen.api.entity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import net.minecraft.entity.EntityTracker;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S38PacketPlayerListItem;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ServerConfigurationManager;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;

import com.liansishen.numen.api.CompanionEvent;
import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.NumenPlugins;
import com.liansishen.numen.api.agent.inbox.EventTypes;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.config.ServerSettings;
import com.liansishen.numen.api.contact.Roster;
import com.liansishen.numen.api.data.ModLanguageData;
import com.liansishen.numen.api.database.Forgetting;
import com.liansishen.numen.api.entity.Attendance.Outside;
import com.liansishen.numen.api.event.NumenEvents;
import com.liansishen.numen.api.gear.GearSlot;
import com.liansishen.numen.api.home.Homes;
import com.liansishen.numen.api.network.NumenNetwork;
import com.liansishen.numen.api.network.payload.CompanionListPayload;
import com.liansishen.numen.api.owner.OwnerPresence;
import com.liansishen.numen.api.permission.PermissionStore;
import com.liansishen.numen.api.platform.ServerLifecycle;
import com.liansishen.numen.api.platform.Services;
import com.liansishen.numen.api.sdk.CompassUtil;
import com.liansishen.numen.api.sdk.Positions;
import com.liansishen.numen.api.seat.ServerSeats;
import com.liansishen.numen.api.task.CompanionTickDispatcher;
import com.liansishen.numen.api.task.Timers;
import com.mojang.authlib.properties.Property;

/**
 * 协调同伴生命周期：建体/离场（{@link CompanionFactory}）、持久名册（{@link CompanionRegistry}）、
 * 皮肤热刷新、死亡/重生、跨维度、醒来、下线与原子遣散（{@link Forgetting}）。
 */
@com.liansishen.numen.api.Internal
public final class Companions {

    private static final Set<UUID> PENDING_RECONCILE = ConcurrentHashMap.newKeySet();
    private static final Set<NumenPlayer> AWAITING_RESPAWN_CLICK = new LinkedHashSet<>();

    static {
        ServerLifecycle.onStopped(PENDING_RECONCILE::clear);
        ServerLifecycle.onStopped(AWAITING_RESPAWN_CLICK::clear);
    }

    private Companions() {}

    public static NumenPlayer summon(MinecraftServer server, UUID ownerUuid, String name, WorldServer world, Vec3d pos) {
        CompanionRegistry reg = CompanionRegistry.get(server);
        UUID existing = findByOwnerName(server, ownerUuid, name);
        if (existing != null) {
            Outside was = reg.find(existing).outside();
            reg.markReturned(existing);
            NumenPlayer back = respawn(server, existing);
            if (back != null) {
                welcomeBack(server, back, was);
                return back;
            }
            reg.remove(existing);
        }
        UUID companionUuid = UUID.randomUUID();
        Vec3d safe = SafeSpawn.findNear(world, pos);
        if (safe != null) {
            pos = safe;
        }
        CompanionRegistry.Entry fresh = new CompanionRegistry.Entry(
            name,
            ownerUuid,
            world.provider.dimensionId,
            BlockPos.of(pos));
        reg.put(companionUuid, fresh);
        NumenPlayer body = CompanionFactory.spawn(server, companionUuid, name, ownerUuid, world, pos);
        reg.put(companionUuid, fresh.movedTo(body.worldObj.provider.dimensionId, blockPosOf(body)));
        return body;
    }

    public record Summoned(NumenPlayer body, IChatComponent problem) {}

    static boolean overLimit(int limit, boolean hers, int owned) {
        return limit > 0 && !hers && owned >= limit;
    }

    public static Summoned summonFor(EntityPlayerMP owner, String name, SummonSetup setup) {
        MinecraftServer server = owner.mcServer;
        if (!MojangSkins.validName(name)) {
            return new Summoned(null, McText.translatable(ModLanguageData.Keys.NOTICE_NAME_INVALID));
        }
        EntityPlayerMP online = server.getConfigurationManager().func_152612_a(name);
        boolean ownSameName = online instanceof NumenPlayer np && np.isOwnedByPlayer(owner.getUniqueID());
        if (online != null && !ownSameName) {
            return new Summoned(null, McText.translatable(ModLanguageData.Keys.NOTICE_NAME_TAKEN, name));
        }
        int limit = new ServerSettings(Homes.of(server).server()).maxCompanions();
        if (overLimit(
            limit,
            findByOwnerName(server, owner.getUniqueID(), name) != null,
            CompanionRegistry.get(server).ownedBy(owner.getUniqueID()).size())) {
            return new Summoned(null, McText.translatable(ModLanguageData.Keys.NOTICE_SUMMON_LIMIT, limit));
        }
        SummonSetup.Prepared prepared = setup.prepare(SummonSetup.checks(owner), name);
        if (prepared.refusal() != null) {
            return new Summoned(null, prepared.refusal());
        }
        WorldServer level = (WorldServer) owner.worldObj;
        NumenPlayer body = summon(server, owner.getUniqueID(), name, level, new Vec3d(owner.posX, owner.posY, owner.posZ));
        prepared.apply(owner, body);
        syncRosterToOwner(server, owner.getUniqueID());
        return new Summoned(body, null);
    }

    public static void applySkin(MinecraftServer server, UUID companion, MojangSkins.Skin skin, String ref) {
        CompanionRegistry reg = CompanionRegistry.get(server);
        CompanionRegistry.Entry entry = reg.find(companion);
        if (entry == null) {
            return;
        }
        String value = skin == null ? "" : skin.value();
        String signature = skin == null ? "" : skin.signature();
        boolean sameLook = entry.skinValue().equals(value);
        reg.put(companion, entry.withSkin(value, signature, ref));
        if (sameLook) {
            syncRosterToOwner(server, entry.owner());
            return;
        }
        NumenPlayer body = NumenPlayer.findByUuid(server, companion);
        if (body != null) {
            refreshSkin(server, body, value, signature);
        }
    }

    private static void refreshSkin(MinecraftServer server, NumenPlayer body, String value, String signature) {
        var properties = body.getGameProfile().getProperties();
        properties.removeAll("textures");
        if (!value.isEmpty()) {
            properties.put("textures", new Property("textures", value, signature.isEmpty() ? null : signature));
        }
        ServerConfigurationManager players = server.getConfigurationManager();
        String name = body.getCommandSenderName();
        // 1.7.10 S38PacketPlayerListItem.readPacketData 限制用户名 <= 16 字符。
        if (name != null && name.length() <= 16) {
            players.sendPacketToAllPlayers(new S38PacketPlayerListItem(name, false, 0));
            players.sendPacketToAllPlayers(new S38PacketPlayerListItem(name, true, body.ping));
        }
        if (body.worldObj instanceof WorldServer world) {
            EntityTracker tracker = world.getEntityTracker();
            tracker.removeEntityFromAllTrackingPlayers(body);
            tracker.addEntityToTracker(body);
        }
    }

    private static UUID findByOwnerName(MinecraftServer server, UUID ownerUuid, String name) {
        return CompanionRoster.findByName(rowsOf(server, ownerUuid), name);
    }

    private static List<CompanionRoster.Row> rowsOf(MinecraftServer server, UUID ownerUuid) {
        List<CompanionRoster.Row> rows = new ArrayList<>();
        for (Map.Entry<UUID, CompanionRegistry.Entry> e : CompanionRegistry.get(server).ownedBy(ownerUuid)) {
            rows.add(new CompanionRoster.Row(e.getKey(), e.getValue().name()));
        }
        return rows;
    }

    public static NumenPlayer respawn(MinecraftServer server, UUID companionUuid) {
        NumenPlayer live = NumenPlayer.findByUuid(server, companionUuid);
        if (live != null) {
            return live;
        }
        CompanionRegistry.Entry entry = CompanionRegistry.get(server).find(companionUuid);
        if (entry == null) {
            return null;
        }
        WorldServer level = server.worldServerForDimension(entry.dimensionId());
        if (level == null) {
            level = server.worldServerForDimension(0);
        }
        return CompanionFactory.spawn(server, companionUuid, entry.name(), entry.owner(), level, (Vec3d) null);
    }

    private static void welcomeBack(MinecraftServer server, NumenPlayer body, Outside was) {
        if (was.why() != Attendance.Why.OWNER) {
            return;
        }
        UUID uuid = body.getUniqueID();
        CompanionRegistry reg = CompanionRegistry.get(server);
        CompanionRegistry.Entry entry = reg.find(uuid);
        long leftAt = entry == null ? -1L : entry.leftAt();
        if (leftAt < 0) {
            return;
        }
        reg.markLeftAt(uuid, -1L);
        long now = server.worldServerForDimension(0).getTotalWorldTime();
        NumenEvents.emit(body, EventTypes.RETURNED, null, returnedText(body, now - leftAt), false);
    }

    static String returnedText(NumenPlayer body, long awayTicks) {
        return "You are back in the world: your owner sent you offline and has summoned you again; about "
            + awayWords(awayTicks) + " passed in the game. You are in "
            + McRegistries.dimensionKey(body.worldObj.provider.dimensionId) + " "
            + Positions.literal(blockPosOf(body))
            + "; your inventory and position are as you left them, nobody moved you.";
    }

    static String awayWords(long ticks) {
        long minutes = Math.max(0L, ticks) / 1200L;
        return minutes < 1 ? "less than a minute" : minutes < 120 ? minutes + " minutes" : minutes / 60 + " hours";
    }

    public static void scheduleReconcile(UUID ownerUuid) {
        PENDING_RECONCILE.add(ownerUuid);
    }

    public static void reconcilePending(MinecraftServer server) {
        drainPending(ownerUuid -> {
            tellRemoved(server, ownerUuid);
            reconcile(server, ownerUuid);
        });
    }

    static void drainPending(Consumer<UUID> reconcile) {
        if (PENDING_RECONCILE.isEmpty()) {
            return;
        }
        List<UUID> due = new ArrayList<>(PENDING_RECONCILE);
        PENDING_RECONCILE.removeAll(due);
        for (UUID ownerUuid : due) {
            try {
                reconcile.accept(ownerUuid);
            } catch (RuntimeException ex) {
                Constants.LOG.error("[numen] reconciling the companions of {} failed", ownerUuid, ex);
            }
        }
    }

    private static void tellRemoved(MinecraftServer server, UUID ownerUuid) {
        EntityPlayerMP owner = findPlayer(server, ownerUuid);
        if (owner == null) {
            return;
        }
        for (Map.Entry<UUID, CompanionRegistry.Entry> e : CompanionRegistry.get(server).ownedBy(ownerUuid)) {
            if (e.getValue().outside().server()) {
                tellRemoved(owner, e.getValue().name(), e.getValue().removedFor());
            }
        }
    }

    public static void reconcile(MinecraftServer server, UUID ownerUuid) {
        for (Map.Entry<UUID, CompanionRegistry.Entry> e : CompanionRegistry.get(server).ownedBy(ownerUuid)) {
            try {
                reconcileCompanion(server, e.getKey());
            } catch (RuntimeException ex) {
                Constants.LOG.error(
                    "[numen] companion {} could not be brought to its proper state, skipped",
                    e.getKey(),
                    ex);
            }
        }
    }

    public static void reconcileCompanion(MinecraftServer server, UUID companionUuid) {
        CompanionRegistry.Entry entry = CompanionRegistry.get(server).find(companionUuid);
        if (entry == null) {
            return;
        }
        NumenPlayer body = NumenPlayer.findByUuid(server, companionUuid);
        boolean ownerPresent = OwnerPresence.present(companionUuid);
        switch (Attendance.move(entry.outside(), ownerPresent, body != null)) {
            case BRING -> respawn(server, companionUuid);
            case LOG_OUT -> dormant(server, body);
            case STAY -> {}
        }
    }

    public static void removedFromOutside(NumenPlayer body, IChatComponent reason) {
        MinecraftServer server = body.mcServer;
        CompanionRegistry reg = CompanionRegistry.get(server);
        CompanionRegistry.Entry entry = reg.find(body.getUniqueID());
        if (entry != null && entry.outside().isOutside()) {
            return;
        }
        String why = reason == null ? "" : reason.getUnformattedText();
        NumenEvents.removed(body, why);
        if (entry != null) {
            reg.markOutside(body.getUniqueID(), Outside.byServer(why));
        }
        CompanionEvents.fire(CompanionEvent.REMOVE, body);
        EntityPlayerMP owner = body.resolveOwnerPlayer();
        if (owner != null) {
            tellRemoved(owner, body.getCommandSenderName(), why);
        }
        syncRosterToOwner(server, body.getOwnerUuid());
    }

    private static void tellRemoved(EntityPlayerMP owner, String name, String why) {
        owner.addChatMessage(McText.translatable(ModLanguageData.Keys.NOTICE_COMPANION_REMOVED, name, why));
    }

    public static void awaitRespawnClick(NumenPlayer body) {
        AWAITING_RESPAWN_CLICK.add(body);
    }

    public static void onDeath(NumenPlayer body) {
        MinecraftServer server = body.mcServer;
        if (server == null) {
            return;
        }
        String cause = body.deathMessage();
        if (cause == null || cause.isBlank()) {
            cause = body.func_110142_aN().func_151521_b().getUnformattedText();
        }
        if (cause == null || cause.isBlank()) {
            cause = "unknown cause";
        }
        boolean keepInventory = body.worldObj.getGameRules().getGameRuleBooleanValue("keepInventory");
        String where = "You died in " + McRegistries.dimensionKey(body.worldObj.provider.dimensionId) + " at "
            + Positions.literal(blockPosOf(body)) + ". "
            + (keepInventory
                ? "This world has keepInventory on, so everything in your inventory is still on you."
                : "What was in your inventory dropped where you died, by the vanilla rules.");
        CompanionTickDispatcher.holderDied(body);
        NumenEvents.died(body, cause, where);
        CompanionEvents.fire(CompanionEvent.DEATH, body);
        awaitRespawnClick(body);
    }

    public static void answerRespawnClicks(MinecraftServer server) {
        if (AWAITING_RESPAWN_CLICK.isEmpty()) {
            return;
        }
        List<NumenPlayer> waiting = new ArrayList<>(AWAITING_RESPAWN_CLICK);
        AWAITING_RESPAWN_CLICK.clear();
        for (NumenPlayer body : waiting) {
            try {
                respawnBody(server, body);
            } catch (RuntimeException ex) {
                Constants.LOG.error("[numen] respawning companion {} failed", body.getUniqueID(), ex);
            }
        }
    }

    private static void respawnBody(MinecraftServer server, NumenPlayer waiting) {
        if (!server.getConfigurationManager().playerEntityList.contains(waiting)) {
            return;
        }
        boolean hadRespawnPoint = waiting.getBedLocation(0) != null;
        boolean throughExitPortal = waiting.playerConqueredTheEnd;
        CompanionEvents.fire(CompanionEvent.REMOVE, waiting);
        NumenPlayer body = waiting.fakeClient().respawn();
        UUID uuid = body.getUniqueID();
        CompanionRegistry reg = CompanionRegistry.get(server);
        CompanionRegistry.Entry entry = reg.find(uuid);
        if (entry != null) {
            reg.put(uuid, entry.movedTo(body.worldObj.provider.dimensionId, blockPosOf(body)));
        }
        CompanionEvents.fire(CompanionEvent.SPAWN, body);
        String spawn = body.getBedLocation(0) != null ? "respawn_point" : "world_spawn";
        String landed = landedText(body, hadRespawnPoint);
        if (throughExitPortal) {
            NumenEvents.emit(
                body,
                EventTypes.DIMENSION_CHANGE,
                Map.of(
                    "to",
                    McRegistries.dimensionKey(body.worldObj.provider.dimensionId),
                    "via",
                    "end_exit_portal",
                    "spawn",
                    spawn),
                "You went through the End's exit portal: " + landed + "Everything you carry is still on you. "
                    + "Nobody moved you beyond that; whether and how to go back to your owner is up to you.",
                true);
            return;
        }
        NumenEvents.emit(
            body,
            EventTypes.RESPAWNED,
            Map.of("spawn", spawn),
            "You respawned: " + landed + "Nobody moved you; whether and how to go back to your owner is up to you.",
            true);
    }

    private static String landedText(NumenPlayer body, boolean hadRespawnPoint) {
        String how = body.getBedLocation(0) != null
            ? "you landed beside your respawn point (the bed you slept in)"
            : hadRespawnPoint
                ? "your respawn point (bed) is gone or blocked, so you landed at the world spawn"
                : "you have no respawn point, so you landed at the world spawn";
        EntityPlayerMP owner = body.resolveOwnerPlayer();
        String ownerPart = owner == null
            ? "Your owner is not online. "
            : owner.worldObj != body.worldObj
                ? "Your owner is in " + McRegistries.dimensionKey(owner.worldObj.provider.dimensionId)
                    + ", not the dimension you are in. "
                : "Your owner is to your " + CompassUtil.compass(body, owner) + ", about "
                    + Math.round(body.getDistanceToEntity(owner)) + " blocks away. ";
        return how + ", in " + McRegistries.dimensionKey(body.worldObj.provider.dimensionId) + " at "
            + Positions.literal(blockPosOf(body)) + ". " + ownerPart;
    }

    public static void syncRosterToOwner(MinecraftServer server, EntityPlayerMP owner) {
        CompanionRegistry reg = CompanionRegistry.get(server);
        List<CompanionListPayload.Entry> list = new ArrayList<>();
        List<CompanionOption> declared = CompanionOptions.declared();
        for (CompanionRoster.Row row : CompanionRoster.build(rowsOf(server, owner.getUniqueID()))) {
            NumenPlayer body = NumenPlayer.findByUuid(server, row.uuid());
            CompanionRegistry.Entry entry = reg.find(row.uuid());
            Map<String, String> chosen = new LinkedHashMap<>();
            for (CompanionOption option : declared) {
                chosen.put(option.id(), CompanionOptions.choice(server, row.uuid(), option.id()));
            }
            list.add(
                new CompanionListPayload.Entry(
                    row.uuid(),
                    row.name(),
                    body != null && body.capabilities.isCreativeMode,
                    entry.outside(),
                    entry.skinRef(),
                    chosen));
        }
        NumenNetwork.sendToPlayer(owner, new CompanionListPayload(reg.worldId(), list, declared));
    }

    public static void syncRosterToOwner(MinecraftServer server, UUID ownerUuid) {
        EntityPlayerMP player = findPlayer(server, ownerUuid);
        if (player != null && !(player instanceof NumenPlayer)) {
            syncRosterToOwner(server, player);
        }
    }

    public static void applyGameMode(EntityPlayerMP owner, NumenPlayer body, boolean creative) {
        if (body == null) {
            return;
        }
        if (creative && !mayChooseCreative(owner)) {
            owner.addChatMessage(McText.translatable(ModLanguageData.Keys.NOTICE_CREATIVE_NEEDS_OP));
            creative = false;
        }
        body.setGameType(creative ? WorldSettings.GameType.CREATIVE : WorldSettings.GameType.SURVIVAL);
    }

    public static boolean mayChooseCreative(EntityPlayerMP owner) {
        return Services.permissions().isGameMaster(owner) || owner.capabilities.isCreativeMode;
    }

    public static void onDimensionChanged(NumenPlayer body) {
        String dim = McRegistries.dimensionKey(body.worldObj.provider.dimensionId);
        NumenEvents.emit(
            body,
            EventTypes.DIMENSION_CHANGE,
            Map.of("to", dim),
            "You entered " + dim + ". Mind this dimension's surroundings and dangers.",
            false);
    }

    public static void onWoke(NumenPlayer body) {
        String attacker = null;
        if (body.hurtTime > 0) {
            String last = body.lastDamageName();
            attacker = last == null || last.isBlank() ? "something" : last;
        }
        boolean day = body.worldObj.isDaytime();
        NumenEvents.emit(
            body,
            EventTypes.WOKE,
            Map.of("cause", attacker != null ? "hurt" : day ? "daybreak" : "other"),
            wokeText(day, attacker),
            true);
    }

    static String wokeText(boolean day, String attacker) {
        if (attacker != null) {
            return "You were hit awake by " + attacker + " and are out of bed. Look around before you decide to fight or get away"
                + (day ? "; it is already day." : "; it is still night.");
        }
        return day
            ? "It is day; you woke up in bed on your own and the night is over. Carry on with what you were doing."
            : "You woke up in bed but it is still night — something woke you (the bed being gone or a teleport would do it). Look around first.";
    }

    public static void dormant(MinecraftServer server, NumenPlayer body) {
        CompanionRegistry reg = CompanionRegistry.get(server);
        CompanionRegistry.Entry prev = reg.find(body.getUniqueID());
        if (prev != null) {
            reg.put(body.getUniqueID(), prev.movedTo(body.worldObj.provider.dimensionId, blockPosOf(body)));
        }
        CompanionFactory.despawn(server, body);
    }

    public static void offline(MinecraftServer server, Collection<UUID> uuids) {
        CompanionRegistry reg = CompanionRegistry.get(server);
        for (UUID uuid : uuids) {
            CompanionRegistry.Entry entry = reg.find(uuid);
            if (entry == null) {
                continue;
            }
            if (!entry.outside().isOutside()) {
                reg.markOutside(uuid, Outside.byOwner());
                NumenPlayer body = NumenPlayer.findByUuid(server, uuid);
                if (body != null) {
                    reg.markLeftAt(uuid, server.worldServerForDimension(0).getTotalWorldTime());
                    NumenEvents.orderedOffline(body);
                }
            }
            reconcileCompanion(server, uuid);
            syncRosterToOwner(server, entry.owner());
        }
    }

    public static void dismiss(MinecraftServer server, NumenPlayer body) {
        dismiss(server, body.getOwnerUuid(), List.of(body.getUniqueID()));
    }

    public static void dismiss(MinecraftServer server, UUID ownerUuid, Collection<UUID> uuids) {
        for (UUID uuid : uuids) {
            NumenPlayer live = NumenPlayer.findByUuid(server, uuid);
            if (live == null) {
                continue;
            }
            dropEverything(live);
            CompanionFactory.despawn(server, live);
        }
        forget(server, ownerUuid, uuids);
    }

    private static void dropEverything(NumenPlayer body) {
        for (GearSlot slot : NumenPlugins.gearSlots(body)) {
            ItemStack worn = slot.swap(null);
            if (!Stacks.isEmpty(worn)) {
                body.func_146097_a(worn, true, false);
            }
        }
        body.inventory.dropAllItems();
    }

    private static void forget(MinecraftServer server, UUID ownerUuid, Collection<UUID> uuids) {
        CompanionRegistry reg = CompanionRegistry.get(server);
        Roster before = ServerSeats.roster();
        Set<UUID> tell = new LinkedHashSet<>();
        if (ownerUuid != null) {
            tell.add(ownerUuid);
        }
        for (UUID uuid : uuids) {
            CompanionRegistry.Entry gone = reg.find(uuid);
            reg.dismissed(uuid);
            if (gone != null) {
                tell.add(gone.owner());
            }
            CompanionStateWatch.forget(uuid);
            ServerSeats.dismissed(uuid);
            Homes.of(server).forgetCompanion(uuid);
            PermissionStore.dismissed(server, uuid);
            Timers.dismissed(server, uuid);
        }
        Forgetting.companions(server, before, ServerSeats.notices(), uuids);
        for (UUID owner : tell) {
            syncRosterToOwner(server, owner);
        }
    }

    public static List<UUID> idsByName(MinecraftServer server, UUID ownerUuid, String name) {
        List<UUID> ids = new ArrayList<>();
        for (Map.Entry<UUID, CompanionRegistry.Entry> e : CompanionRegistry.get(server).ownedBy(ownerUuid)) {
            if (e.getValue().name().equalsIgnoreCase(name)) {
                ids.add(e.getKey());
            }
        }
        return ids;
    }

    public static boolean owns(MinecraftServer server, UUID ownerUuid, UUID companion) {
        NumenPlayer body = NumenPlayer.findByUuid(server, companion);
        if (body != null) {
            return body.isOwnedByPlayer(ownerUuid);
        }
        CompanionRegistry.Entry entry = CompanionRegistry.get(server).find(companion);
        return entry != null && entry.owner().equals(ownerUuid);
    }

    private static BlockPos blockPosOf(NumenPlayer body) {
        return BlockPos.of(body.posX, body.posY, body.posZ);
    }

    private static EntityPlayerMP findPlayer(MinecraftServer server, UUID uuid) {
        if (server == null || server.getConfigurationManager() == null || uuid == null) {
            return null;
        }
        for (EntityPlayerMP p : server.getConfigurationManager().playerEntityList) {
            if (uuid.equals(p.getUniqueID())) {
                return p;
            }
        }
        return null;
    }
}
