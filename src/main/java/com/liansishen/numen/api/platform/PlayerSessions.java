package com.liansishen.numen.api.platform;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.data.ModLanguageData.Keys;
import com.liansishen.numen.api.database.WorldDatabase;
import com.liansishen.numen.api.entity.Companions;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.network.NumenNetwork;
import com.liansishen.numen.api.network.payload.ServerHelloPayload;
import com.liansishen.numen.api.owner.OwnerPresence;
import com.liansishen.numen.api.owner.Presence;
import com.liansishen.numen.api.records.PeopleBook;

public final class PlayerSessions {

    private PlayerSessions() {}

    public static IChatComponent clientRequired() {
        return McText.translatableWithFallback(
            Keys.CLIENT_REQUIRED,
            "This server runs Numen %s. Install the same version of Numen on your client to join.",
            Services.platform().modVersion(Constants.MOD_ID));
    }

    public static void joined(EntityPlayerMP player) {
        if (player instanceof NumenPlayer) {
            return;
        }
        Companions.scheduleReconcile(player.getUniqueID());
        String person = player.getUniqueID().toString();
        String name = player.getGameProfile().getName();
        long now = System.currentTimeMillis();
        WorldDatabase.keep(
            WorldDatabase.of(player.mcServer),
            "remember the person " + person,
            tx -> PeopleBook.put(tx, person, name, now));
        channelReady(player);
    }

    public static void channelReady(EntityPlayerMP player) {
        if (player instanceof NumenPlayer || !player.mcServer.getConfigurationManager().playerEntityList.contains(player)
            || !Services.network().canSend(player, ServerHelloPayload.TYPE)
            || !Presence.announce(player.getUniqueID())) {
            Constants.LOG.debug("[numen-net] channelReady skipped for {}", player == null ? "null" : player.getUniqueID());
            return;
        }
        Constants.LOG.debug("[numen-net] sending ServerHelloPayload(v{}) to {}", Presence.PROTOCOL, player.getUniqueID());
        NumenNetwork.sendToPlayer(player, new ServerHelloPayload(Presence.PROTOCOL));
    }

    public static void left(EntityPlayerMP player) {
        if (!(player instanceof NumenPlayer)) {
            UUID id = player.getUniqueID();
            OwnerPresence.playerLeft(player.mcServer, id);
            Companions.scheduleReconcile(id);
            Presence.left(id);
            NumenNetwork.disconnected(id);
        }
    }

    public static void changedDimension(EntityPlayerMP player) {
        if (player instanceof NumenPlayer companion) {
            Companions.onDimensionChanged(companion);
        }
    }
}
