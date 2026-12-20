package com.liansishen.numen.api.permission;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.ActionGate;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.permission.Settings;

/**
 * 权限层的唯一入口，并通过 {@link #installGate()} 正式接通 {@link ActionGate}。
 */
public final class Permission {

    public static final int OWNER_RADIUS_CHUNKS = 10;

    private Permission() {}

    public static Gate gateFor(NumenPlayer companion) {
        WorldServer level = companion.getServerForPlayer();
        UUID owner = companion.getOwnerUuid();
        Actor actor = new Actor(companion.getUniqueID(), companion.getCommandSenderName(), owner, siblingsOf(companion));
        BlockPos pos = BlockPos.of(companion.posX, companion.posY, companion.posZ);
        return new Gate(
            actor,
            settingsOf(companion),
            Owners.around(level, pos, OWNER_RADIUS_CHUNKS),
            ConsentDesk.of(companion).granted());
    }

    private static Set<UUID> siblingsOf(NumenPlayer companion) {
        UUID owner = companion.getOwnerUuid();
        Set<UUID> siblings = new HashSet<>();
        if (owner != null && companion.mcServer != null && companion.mcServer.getConfigurationManager() != null) {
            for (EntityPlayerMP body : companion.mcServer.getConfigurationManager().playerEntityList) {
                if (body != companion && body instanceof NumenPlayer other && other.isOwnedByPlayer(owner)) {
                    siblings.add(other.getUniqueID());
                }
            }
        }
        return siblings;
    }

    public static Verdict judge(NumenPlayer companion, Action action) {
        return gateFor(companion).judgeLive(action, companion.getServerForPlayer());
    }

    public static Settings settingsOf(NumenPlayer companion) {
        UUID owner = companion.getOwnerUuid();
        if (owner == null || companion.mcServer == null) {
            return Settings.FACTORY;
        }
        return PermissionStore.of(companion.mcServer, owner).settingsOf(companion.getUniqueID());
    }

    public static void installGate() {
        ActionGate.install((companion, world, request) -> {
            Action action = toAction(request);
            if (action == null) {
                return ActionGate.Decision.ALLOW;
            }
            Gate gate = gateFor(companion);
            Verdict verdict = gate.judgeLive(action, world);
            if (verdict.allowed()) {
                return ActionGate.Decision.ALLOW;
            }
            if (verdict.denies()) {
                return new ActionGate.Decision.Deny(verdict.reason(), verdict);
            }
            return new ActionGate.Decision.Ask(verdict.reason(), verdict, gate.consentItem(action, verdict));
        });
    }

    private static Action toAction(ActionGate.Request request) {
        return switch (request.kind()) {
            case BREAK_BLOCK -> Action.breakBlock(request.pos(), request.state());
            case PLACE_BLOCK -> Action.place(request.pos(), request.state(), request.item());
            case USE_BLOCK -> Action.useBlock(request.pos(), request.state());
            case USE_ITEM -> Action.useItem(request.item());
            case ATTACK_ENTITY -> Action.attack(request.entity());
            case USE_ENTITY -> Action.useEntity(request.entity());
        };
    }
}
