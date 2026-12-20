package com.liansishen.numen.api.owner;

import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.config.Authority;
import com.liansishen.numen.api.entity.Companions;
import com.liansishen.numen.api.network.NumenNetwork;
import com.liansishen.numen.api.network.payload.ConsentRequestPayload;
import com.liansishen.numen.api.network.payload.HelloAckPayload;
import com.liansishen.numen.api.network.payload.LibraryPayload;
import com.liansishen.numen.api.permission.ConsentDesk;
import com.liansishen.numen.api.platform.PlayerSessions;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

/**
 * 服务端对主人客户端的答复与推送：握手、名册、库、征询。
 * 线程：服务端主线程。
 */
public final class Replies {

    private Replies() {}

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
            if (player.playerNetServerHandler != null) {
                player.playerNetServerHandler.kickPlayerFromServer(PlayerSessions.clientRequired().getUnformattedText());
            }
        }
    }

    public static void ready(EntityPlayerMP player, Set<String> provided) {
        if (!Presence.ready(player.getUniqueID(), provided)) {
            return;
        }
        NumenNetwork.sendToPlayer(player, new HelloAckPayload());
        Companions.syncRosterToOwner(player.mcServer, player);
        ConsentDesk.resendTo(player);
    }

    public static void library(EntityPlayerMP player, String kind, String op, String json, long request) {
        JsonObject body = new JsonObject();
        try {
            if (JsonParser.parseString(json) instanceof JsonObject parsed) {
                body = parsed;
            }
        } catch (RuntimeException unreadable) {
            // 读不懂的请求体当空，由各库按缺字段拒绝
        }
        MinecraftServer server = player.mcServer;
        Libraries.Result result = Libraries.of(server).handle(player.getUniqueID(), Authority.isAdmin(player), kind, op, body);
        NumenNetwork.sendToPlayer(
            player,
            new LibraryPayload(kind, result.entries(), result.problem() == null ? "" : result.problem(), request));
        if (result.shared()) {
            share(server, player, kind);
        }
    }

    public static void share(MinecraftServer server, EntityPlayerMP except, String kind) {
        Libraries libraries = Libraries.of(server);
        for (EntityPlayerMP other : server.getConfigurationManager().playerEntityList) {
            if (other != except && Presence.hasClient(other.getUniqueID())) {
                NumenNetwork.sendToPlayer(
                    other,
                    new LibraryPayload(kind, libraries.view(other.getUniqueID(), Authority.isAdmin(other), kind), ""));
            }
        }
    }

    public static void pushTo(MinecraftServer server, UUID owner, String kind) {
        EntityPlayerMP player = findPlayer(server, owner);
        if (player != null && Presence.hasClient(owner)) {
            NumenNetwork.sendToPlayer(
                player,
                new LibraryPayload(kind, Libraries.of(server).view(owner, Authority.isAdmin(player), kind), ""));
        }
    }

    public static void permission(MinecraftServer server, UUID owner) {
        pushTo(server, owner, Libraries.PERMISSION);
    }

    public static void consent(EntityPlayerMP owner, String companion, ConsentRequestPayload request) {
        if (owner != null && request != null) {
            NumenNetwork.sendToPlayer(owner, request);
        }
    }

    public static void systemMessage(EntityPlayerMP owner, IChatComponent message) {
        if (owner != null && message != null) {
            owner.addChatMessage(message);
        }
    }

    public static IChatComponent empty() {
        return McText.literal("");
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
