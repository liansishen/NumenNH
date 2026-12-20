package com.liansishen.numen.plugins.minecraft.debug;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.platform.Services;
import com.liansishen.numen.plugins.minecraft.nav.Trip;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Edit;
import com.liansishen.numen.plugins.minecraft.pathing.search.Route;

/**
 * 服务端寻路调试状态发布器：每 5 tick 将在走同伴的当前路线发送给开启 {@code /numen path} 的同维度玩家。
 */
public final class PathDebugRenderer {

    private static final int INTERVAL = 5;
    private static int tickCounter;

    private PathDebugRenderer() {}

    public static void serverTick(MinecraftServer server) {
        if (!PathDebug.anyEnabled() || server == null || server.getConfigurationManager() == null) {
            return;
        }
        if (++tickCounter % INTERVAL != 0) {
            return;
        }
        List<EntityPlayerMP> players = server.getConfigurationManager().playerEntityList;
        for (EntityPlayerMP body : players) {
            if (!(body instanceof NumenPlayer companion)) {
                continue;
            }
            Trip trip = Trip.current(companion);
            if (trip == null) {
                continue;
            }
            WorldServer level = companion.getServerForPlayer();
            List<EntityPlayerMP> viewers = new ArrayList<>();
            for (EntityPlayerMP p : players) {
                if (PathDebug.isEnabled(p.getUniqueID()) && p.worldObj == level
                    && Services.network().canSend(p, PathDebugPayload.TYPE)) {
                    viewers.add(p);
                }
            }
            if (viewers.isEmpty()) {
                continue;
            }
            PathDebugPayload payload = snapshot(companion, trip);
            for (EntityPlayerMP viewer : viewers) {
                Services.network().sendToPlayer(viewer, payload);
            }
        }
    }

    private static PathDebugPayload snapshot(NumenPlayer companion, Trip trip) {
        List<Long> path = new ArrayList<>();
        List<Long> toBreak = new ArrayList<>();
        List<Long> toPlace = new ArrayList<>();
        List<Route.Leg> legs = trip.remaining();
        if (!legs.isEmpty()) {
            path.add(legs.get(0).maneuver().from().asLong());
        }
        for (Route.Leg leg : legs) {
            path.add(leg.maneuver().to().asLong());
            for (Edit edit : leg.maneuver().edits()) {
                if (edit instanceof Edit.Dig dig) {
                    toBreak.add(dig.pos().asLong());
                } else if (edit instanceof Edit.Place place) {
                    toPlace.add(place.pos().asLong());
                }
            }
        }
        return new PathDebugPayload(
            companion.getUniqueID(),
            path,
            List.of(),
            List.of(),
            toBreak,
            toPlace,
            List.of(),
            List.of(trip.toward().asLong()),
            List.of());
    }
}
