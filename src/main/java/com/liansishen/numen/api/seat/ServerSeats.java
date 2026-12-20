package com.liansishen.numen.api.seat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import net.minecraft.entity.player.EntityPlayerMP;

import com.liansishen.numen.api.CompanionEvent;
import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.inbox.EventQueue;
import com.liansishen.numen.api.agent.request.TaskReport;
import com.liansishen.numen.api.contact.Notice;
import com.liansishen.numen.api.contact.Roster;
import com.liansishen.numen.api.entity.CompanionEvents;
import com.liansishen.numen.api.entity.CompanionRegistry;
import com.liansishen.numen.api.event.NumenEvents;
import com.liansishen.numen.api.network.NumenNetwork;
import com.liansishen.numen.api.network.Wire;
import com.liansishen.numen.api.network.payload.SeatPayload;
import com.liansishen.numen.api.platform.ServerLifecycle;
import com.liansishen.numen.api.plugin.ClientMods;
import com.liansishen.numen.api.plugin.Registrations;
import com.liansishen.numen.api.program.ClientTransport;
import com.liansishen.numen.mcp.rpc.RpcException;
import com.liansishen.numen.mcp.rpc.RpcMessage;

public final class ServerSeats {

    private static final ServerSeatWorld WORLD = new ServerSeatWorld();
    private static final Seats SEATS = new Seats(WORLD, Executors.newVirtualThreadPerTaskExecutor());

    private ServerSeats() {}

    public static void register() {
        ServerLifecycle.onStarted(server -> {
            WORLD.start(server, SEATS.transport());
            ClientMods.bindOwners(companion -> {
                CompanionRegistry.Entry entry = CompanionRegistry.get(server).find(companion);
                return entry == null ? null : entry.owner();
            });
        });
        ServerLifecycle.onStopped(() -> {
            SEATS.clear();
            WORLD.stop();
        });
        ServerLifecycle.onReloaded(server -> SEATS.catalogChanged());
        Registrations.onChanged(SEATS::catalogChanged);
        CompanionEvents.subscribe(CompanionEvent.SPAWN, body -> SEATS.bodyEntered(body.getUniqueID()));
        NumenEvents.onDelivered(SEATS::publish);
    }

    public static SeatPipe pipe(UUID player, Executor clientMain, Executor clientHandlers) {
        return SeatPipe.connect(SEATS, player, clientMain, clientHandlers);
    }

    public static ClientTransport transport() {
        return SEATS.transport();
    }

    public static void received(SeatPayload payload, EntityPlayerMP player) {
        RpcMessage message;
        try {
            message = payload.message();
        } catch (RpcException unreadable) {
            Constants.LOG.warn(
                "[numen-seat] dropped an unreadable message from {}: {}",
                player.getUniqueID(),
                unreadable.getMessage());
            return;
        }
        SEATS.connectionOf(
            player.getUniqueID(),
            reply -> NumenNetwork.sendToPlayer(player, SeatPayload.frame(Wire.TO_CLIENT, reply)))
            .receive(message);
    }

    public static Notice.Sink notices() {
        return SEATS.notices();
    }

    public static Roster roster() {
        return WORLD.roster(Map.of());
    }

    public static void left(UUID player) {
        SEATS.left(player);
    }

    public static boolean occupied(UUID companion) {
        return SEATS.seated(companion) != null;
    }

    public static SeatState state(UUID companion) {
        return WORLD.state(companion);
    }

    public static void tell(UUID companion, String type, String text) {
        SEATS.publish(companion, NumenEvents.entry(WORLD.dayTime(), type, null, text, System.currentTimeMillis(), false));
    }

    public static void hear(UUID companion, EventQueue.Entry entry) {
        SEATS.publish(companion, entry);
    }

    public static long dayTime() {
        return WORLD.dayTime();
    }

    public static void task(UUID companion, TaskReport report) {
        WORLD.task(companion, report);
    }

    public static void dismissed(UUID companion) {
        WORLD.forget(companion);
        SEATS.dismissed(companion);
    }
}
