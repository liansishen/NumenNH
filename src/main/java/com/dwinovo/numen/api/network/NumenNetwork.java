package com.dwinovo.numen.api.network;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayerMP;

import com.dwinovo.numen.api.Constants;
import com.dwinovo.numen.api.compat.ServerMainThread;
import com.dwinovo.numen.api.compat.net.Payload;
import com.dwinovo.numen.api.compat.net.PayloadType;
import com.dwinovo.numen.api.compat.net.StreamCodec;
import com.dwinovo.numen.api.network.payload.ClientCapsPayload;
import com.dwinovo.numen.api.network.payload.ConsentRequestPayload;
import com.dwinovo.numen.api.network.payload.FragmentPayload;
import com.dwinovo.numen.api.network.payload.HelloAckPayload;
import com.dwinovo.numen.api.network.payload.HelloPayload;
import com.dwinovo.numen.api.network.payload.ServerHelloPayload;
import com.dwinovo.numen.api.owner.Presence;
import com.dwinovo.numen.api.platform.Services;
import com.dwinovo.numen.api.platform.services.INetworkChannel.Execution;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/**
 * 模组自定义载荷统一注册与收发中心（节点 1.1 先注册分片与握手载荷，后续节点继续补充）。
 */
public final class NumenNetwork {

    private record Route<H>(StreamCodec<? super ByteBuf, Payload> codec, H handler, Execution execution) {}

    private static final Map<PayloadType<?>, Route<Consumer<Payload>>> TO_CLIENT = new HashMap<>();
    private static final Map<PayloadType<?>, Route<BiConsumer<Payload, EntityPlayerMP>>> TO_SERVER = new HashMap<>();

    private static final Fragments.Inbox FROM_SERVER = new Fragments.Inbox(Wire.TO_CLIENT);
    private static final Map<UUID, Fragments.Inbox> FROM_CLIENTS = new ConcurrentHashMap<>();
    private static final UplinkBudget UPLINK = new UplinkBudget(
        Wire.MESSAGE_BYTES,
        Wire.UPLINK_BYTES_PER_SECOND,
        System::nanoTime);
    private static final UplinkLane TO_SERVER_LANE = new UplinkLane(
        new TokenBucket(Wire.MESSAGE_BYTES / 2, Wire.UPLINK_BYTES_PER_SECOND, System::nanoTime),
        packet -> Services.network().sendToServer(packet));

    private static volatile boolean registered;

    private NumenNetwork() {}

    public static void sendToPlayer(EntityPlayerMP player, Payload payload) {
        if (payload.type() != ServerHelloPayload.TYPE && !Presence.hasClient(player.getUniqueID())) {
            return;
        }
        if (!Services.network().canSend(player, payload.type())) {
            return;
        }
        for (Payload packet : Fragments.packets(Wire.TO_CLIENT, route(TO_CLIENT, payload).codec(), payload,
            Unpooled::buffer)) {
            Services.network().sendToPlayer(player, packet);
        }
    }

    public static void sendToServer(Payload payload) {
        TO_SERVER_LANE.submit(
            Fragments.packets(Wire.TO_SERVER, route(TO_SERVER, payload).codec(), payload, Unpooled::buffer));
    }

    private static <R> R route(Map<PayloadType<?>, R> table, Payload payload) {
        R route = table.get(payload.type());
        if (route == null) {
            throw new IllegalArgumentException(payload.type().id() + " is not registered in this direction");
        }
        return route;
    }

    public static void fragmentFromClient(FragmentPayload fragment, EntityPlayerMP from) {
        Fragments.Inbox inbox = FROM_CLIENTS.computeIfAbsent(from.getUniqueID(), id -> new Fragments.Inbox(Wire.TO_SERVER));
        if (!UPLINK.admit(from.getUniqueID(), fragment.chunk().length)) {
            Constants.LOG.warn(
                "[numen-net] dropped a fragment of a message from {}: over the uplink budget",
                from.getUniqueID());
            inbox.clear();
            return;
        }
        Payload whole = assembled(inbox, fragment);
        if (whole == null) {
            return;
        }
        Route<BiConsumer<Payload, EntityPlayerMP>> route = route(TO_SERVER, whole);
        if (route.execution() == Execution.MAIN && !ServerMainThread.isSameThread(from.mcServer)) {
            ServerMainThread.execute(from.mcServer, () -> route.handler().accept(whole, from));
        } else {
            route.handler().accept(whole, from);
        }
    }

    public static void fragmentFromServer(FragmentPayload fragment) {
        Payload whole = assembled(FROM_SERVER, fragment);
        if (whole != null) {
            route(TO_CLIENT, whole).handler().accept(whole);
        }
    }

    public static Payload assembled(Fragments.Inbox inbox, FragmentPayload fragment) {
        switch (inbox.accept(fragment)) {
            case Fragments.Pending pending -> {
                return null;
            }
            case Fragments.Rejected rejected -> {
                Constants.LOG.warn("[numen-net] dropped a fragmented message: {}", rejected.why());
                return null;
            }
            case Fragments.Complete whole -> {
                PayloadType<?> kind = new PayloadType<>(whole.kind());
                Route<?> route = inbox.direction() == Wire.TO_SERVER ? TO_SERVER.get(kind) : TO_CLIENT.get(kind);
                Payload payload = route == null ? null : Fragments.decode(route.codec(), whole.bytes());
                if (!(payload instanceof Wire.Fragmentable)) {
                    Constants.LOG.warn(
                        "[numen-net] dropped a fragmented {}: not a payload that goes as fragments",
                        whole.kind());
                    return null;
                }
                return payload;
            }
        }
    }

    public static void disconnected(UUID player) {
        UPLINK.forget(player);
        Fragments.Inbox inbox = FROM_CLIENTS.remove(player);
        if (inbox != null) {
            inbox.clear();
        }
    }

    public static void disconnectedFromServer() {
        FROM_SERVER.clear();
        TO_SERVER_LANE.reset();
    }

    @SuppressWarnings("unchecked")
    private static <C> C erased(Object value) {
        return (C) value;
    }

    private static <T extends Payload> void toClient(PayloadType<T> type, StreamCodec<? super ByteBuf, T> codec,
        Consumer<T> handler) {
        TO_CLIENT.put(type, new Route<>(erased(codec), erased(handler), Execution.MAIN));
        Services.network().registerServerToClient(type, codec, handler);
    }

    private static <T extends Payload> void toServer(PayloadType<T> type, StreamCodec<? super ByteBuf, T> codec,
        BiConsumer<T, EntityPlayerMP> handler) {
        toServer(type, codec, handler, Execution.MAIN);
    }

    private static <T extends Payload> void toServer(PayloadType<T> type, StreamCodec<? super ByteBuf, T> codec,
        BiConsumer<T, EntityPlayerMP> handler, Execution execution) {
        TO_SERVER.put(type, new Route<>(erased(codec), erased(handler), execution));
        Services.network().registerClientToServer(type, codec, handler, execution);
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;

        toServer(FragmentPayload.TO_SERVER, FragmentPayload.TO_SERVER_CODEC, NumenNetwork::fragmentFromClient,
            Execution.NETWORK);
        toClient(FragmentPayload.TO_CLIENT, FragmentPayload.TO_CLIENT_CODEC, NumenNetwork::fragmentFromServer);

        toClient(ServerHelloPayload.TYPE, ServerHelloPayload.STREAM_CODEC, ServerHelloPayload::handle);
        toServer(HelloPayload.TYPE, HelloPayload.STREAM_CODEC, HelloPayload::handle);
        toServer(ClientCapsPayload.TYPE, ClientCapsPayload.STREAM_CODEC, ClientCapsPayload::handle);
        toClient(HelloAckPayload.TYPE, HelloAckPayload.STREAM_CODEC, HelloAckPayload::handle);
        toClient(ConsentRequestPayload.TYPE, ConsentRequestPayload.STREAM_CODEC, ConsentRequestPayload::handle);
    }
}
