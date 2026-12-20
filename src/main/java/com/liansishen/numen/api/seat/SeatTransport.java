package com.liansishen.numen.api.seat;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import com.liansishen.numen.api.plugin.ClientMods;
import com.liansishen.numen.api.program.ClientTransport;
import com.liansishen.numen.mcp.rpc.RpcException;
import com.liansishen.numen.mcp.rpc.RpcPeer;
import com.liansishen.numen.script.ApiReply;
import com.liansishen.numen.script.ErrorKind;

final class SeatTransport implements ClientTransport {

    private record Waiting(SeatConnection on, RpcPeer.Outgoing call) {}

    private final Seats seats;
    private final Map<String, Waiting> waiting = new ConcurrentHashMap<>();

    SeatTransport(Seats seats) {
        this.seats = seats;
    }

    @Override
    public void request(Request request, Consumer<String> done) {
        Seat seat = seats.seated(request.companion());
        SeatConnection on = seat == null ? null : seat.connection();
        if (on == null) {
            done.accept(failure(request, "its owner's client has not opened her seat, so nothing there can answer"));
            return;
        }
        String namespace = request.function().substring(0, request.function().indexOf('.'));
        if (!ClientMods.offeredToOwner(seat.owner, namespace)) {
            done.accept(ApiReply.error(
                ErrorKind.NO_FUNCTION,
                request.function() + " needs the " + ClientMods.target(namespace)
                    + " mod on your owner's client, and it is not installed there",
                null,
                null).toString());
            return;
        }
        Waiting mine = new Waiting(on, on.callClient(request));
        waiting.put(request.callId(), mine);
        mine.call().result().whenComplete((reply, failed) -> {
            if (waiting.remove(request.callId(), mine)) {
                String answer = failed == null ? reply.toString() : failure(request, failed);
                seats.world().main().execute(() -> done.accept(answer));
            }
        });
    }

    @Override
    public void cancel(String callId) {
        Waiting gone = waiting.remove(callId);
        if (gone != null) {
            gone.on().cancelCall(gone.call(), "the program no longer waits for the answer");
        }
    }

    private static String failure(Request request, Throwable failed) {
        if (failed instanceof RpcException refused) {
            return failure(request, "it failed there: " + refused.error().message());
        }
        if (failed instanceof IOException unsent) {
            return failure(request, "the message to it failed: " + unsent.getMessage());
        }
        return failure(request, "it failed: " + failed);
    }

    private static String failure(Request request, String why) {
        return ApiReply.error(
            ErrorKind.FAILED,
            request.function() + " runs on your owner's client, and " + why,
            null,
            null).toString();
    }
}
