package com.dwinovo.numen.api.owner;

import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import com.dwinovo.numen.api.Constants;
import com.dwinovo.numen.api.compat.McText;
import com.dwinovo.numen.api.network.NumenNetwork;
import com.dwinovo.numen.api.network.payload.ConsentRequestPayload;
import com.dwinovo.numen.api.network.payload.HelloAckPayload;
import com.dwinovo.numen.api.permission.ConsentDesk;

/**
 * 服务端对主人客户端的答复与推送。节点 1.3B 会通过钩子注入 {@code Libraries} 与 {@code Companions.syncRosterToOwner}。
 */
public final class Replies {

    private static volatile BiConsumer<MinecraftServer, UUID> permissionSyncHook = (server, owner) -> {};
    private static volatile BiConsumer<MinecraftServer, EntityPlayerMP> rosterSyncHook = (server, owner) -> {};
    private static volatile Consumer<EntityPlayerMP> disconnectHook = player -> {
        if (player.playerNetServerHandler != null) {
            player.playerNetServerHandler.kickPlayerFromServer("Numen client protocol mismatch");
        }
    };

    private Replies() {}

    public static void setPermissionSyncHook(BiConsumer<MinecraftServer, UUID> hook) {
        permissionSyncHook = hook != null ? hook : (server, owner) -> {};
    }

    public static void setRosterSyncHook(BiConsumer<MinecraftServer, EntityPlayerMP> hook) {
        rosterSyncHook = hook != null ? hook : (server, owner) -> {};
    }

    public static void setDisconnectHook(Consumer<EntityPlayerMP> hook) {
        disconnectHook = hook != null ? hook : player -> {};
    }

    public static void hello(EntityPlayerMP player, int protocol, Set<String> provided) {
        reported(player, protocol);
        ready(player, provided);
    }

    public static void hello(EntityPlayerMP player, int protocol) {
        hello(player, protocol, Set.of());
    }

    public static void reported(EntityPlayerMP player, int protocol) {
        if (!Presence.reported(player.getUniqueID(), protocol)) {
            Constants.LOG.info(
                "[numen-net] client of {} speaks protocol {}, this server {}: refused",
                player.getUniqueID(),
                protocol,
                Presence.PROTOCOL);
            disconnectHook.accept(player);
        }
    }

    public static void ready(EntityPlayerMP player, Set<String> provided) {
        if (!Presence.ready(player.getUniqueID(), provided)) {
            return;
        }
        NumenNetwork.sendToPlayer(player, new HelloAckPayload());
        rosterSyncHook.accept(player.mcServer, player);
        ConsentDesk.resendTo(player);
    }

    public static void permission(MinecraftServer server, UUID owner) {
        permissionSyncHook.accept(server, owner);
    }

    public static void consent(EntityPlayerMP owner, String companion, ConsentRequestPayload request) {
        if (owner != null && request != null) {
            NumenNetwork.sendToPlayer(owner, request);
        }
    }

    public static void systemMessage(EntityPlayerMP owner, net.minecraft.util.IChatComponent message) {
        if (owner != null && message != null) {
            owner.addChatMessage(message);
        }
    }

    public static net.minecraft.util.IChatComponent empty() {
        return McText.literal("");
    }
}
