package com.liansishen.numen.api.seat;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.Executor;

import com.liansishen.numen.api.network.Fragments;
import com.liansishen.numen.api.network.Wire;
import com.liansishen.numen.api.network.payload.SeatPayload;
import com.liansishen.numen.mcp.rpc.RpcException;
import com.liansishen.numen.mcp.rpc.RpcMessage;

public final class SeatPipe {

    private final Seats seats;
    private final UUID player;
    private final SeatClient client;
    private volatile boolean silent;

    private SeatPipe(Seats seats, UUID player, Executor clientMain, Executor clientHandlers) {
        this.seats = seats;
        this.player = player;
        SeatConnection[] server = new SeatConnection[1];
        this.client = new SeatClient(clientMain, clientHandlers, message -> {
            if (!silent) {
                server[0].receive(crossed(Wire.TO_SERVER, message));
            }
        });
        server[0] = seats.connectionOf(player, message -> client.receive(crossed(Wire.TO_CLIENT, message)));
    }

    public static SeatPipe connect(Seats seats, UUID player, Executor clientMain, Executor clientHandlers) {
        return new SeatPipe(seats, player, clientMain, clientHandlers);
    }

    public SeatClient client() {
        return client;
    }

    public void silence() {
        silent = true;
    }

    public void disconnect() {
        seats.left(player);
        client.close();
    }

    private static RpcMessage crossed(Wire direction, RpcMessage message) throws IOException {
        SeatPayload sent = SeatPayload.frame(direction, message);
        try {
            return Fragments.crossed(direction, SeatPayload.codecOf(direction), sent).message();
        } catch (RpcException unreadable) {
            throw new IOException("the message did not survive the wire: " + unreadable.getMessage(), unreadable);
        }
    }
}
