package com.dwinovo.numen.plugins.minecraft.nav;

import java.util.List;

import net.minecraft.item.Item;

import com.dwinovo.numen.api.compat.Vec3d;
import com.dwinovo.numen.api.entity.BodyTrace;
import com.dwinovo.numen.api.entity.NumenPlayer;
import com.dwinovo.numen.api.permission.Permission;
import com.dwinovo.numen.plugins.minecraft.combat.Menace;
import com.dwinovo.numen.plugins.minecraft.pathing.api.Navigator;
import com.dwinovo.numen.plugins.minecraft.pathing.api.Ports;
import com.dwinovo.numen.plugins.minecraft.pathing.api.Snapshots;
import com.dwinovo.numen.plugins.minecraft.pathing.api.Trace;
import com.dwinovo.numen.plugins.minecraft.pathing.plan.CostModel;
import com.dwinovo.numen.plugins.minecraft.pathing.plan.Materials;
import com.dwinovo.numen.plugins.minecraft.pathing.plan.TerrainPolicy;
import com.dwinovo.numen.plugins.minecraft.pathing.plan.Threats;
import com.dwinovo.numen.plugins.minecraft.pathing.spec.RouteSpec;
import com.dwinovo.numen.shaded.gson.JsonArray;
import com.dwinovo.numen.shaded.gson.JsonObject;

/**
 * 同伴接入寻路的端口装配点（1.7.10，使用 {@code com.dwinovo.numen.shaded.gson}）。
 */
public final class CompanionPorts {

    private static final double DANGER_SCAN = 16.0;

    private CompanionPorts() {}

    public static Threats dangers(NumenPlayer player) {
        return () -> Menace.dangers(player, DANGER_SCAN);
    }

    public static Navigator navigator(NumenPlayer player, Threats threats, List<Item> materials) {
        return Navigator.of(
            new CompanionBody(player),
            new Ports(
                terrain(player),
                materials(player, materials),
                threats,
                NavClock.of(player.mcServer),
                pathTrail(player)));
    }

    private static Trace pathTrail(NumenPlayer player) {
        return event -> BodyTrace.of(player).event("path", pathBody(event));
    }

    private static JsonObject pathBody(Trace.PathEvent event) {
        JsonObject o = new JsonObject();
        o.addProperty("outcome", event.outcome());
        put(o, "at", event.at());
        if (event.cell() != null) {
            put(o, "cell", Vec3d.atCenterOf(event.cell()));
        }
        if (event.reason() != null) {
            o.addProperty("reason", event.reason());
        }
        o.addProperty("ticks", event.ticks());
        o.addProperty("steps", event.steps());
        if (!event.replans().isEmpty()) {
            JsonObject replans = new JsonObject();
            event.replans().forEach(replans::addProperty);
            o.add("replans", replans);
        }
        return o;
    }

    private static void put(JsonObject o, String key, Vec3d v) {
        if (v == null) {
            return;
        }
        JsonArray a = new JsonArray();
        a.add(v.x());
        a.add(v.y());
        a.add(v.z());
        o.add(key, a);
    }

    static CostModel model(NumenPlayer player, RouteSpec spec) {
        return CostModel.of(
            spec,
            Snapshots.of(player),
            terrain(player),
            materials(player, ThrowawayBlocks.factory()),
            dangers(player));
    }

    private static TerrainPolicy terrain(NumenPlayer player) {
        return new GateTerrain(Permission.gateFor(player));
    }

    private static Materials materials(NumenPlayer player, List<Item> materials) {
        return () -> ThrowawayBlocks.next(player, materials);
    }
}
