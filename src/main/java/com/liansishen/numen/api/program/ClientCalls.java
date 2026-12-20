package com.liansishen.numen.api.program;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import com.liansishen.numen.api.sdk.Dispatcher;
import com.liansishen.numen.script.ApiReply;
import com.liansishen.numen.script.ErrorKind;
import com.liansishen.numen.script.Invocation;

/**
 * 客户端函数向主人客户端发反向请求。
 */
final class ClientCalls implements ProgramCalls {

    private record Pending(long deadline, Invocation invocation, Consumer<String> done) {}

    private final UUID companion;
    private final MainQueue.Lane lane;
    private final ClientTransport transport;
    private final LongSupplier ticks;

    private final Map<String, Pending> pending = new LinkedHashMap<>();
    private boolean closed;

    ClientCalls(UUID companion, MainQueue.Lane lane, ClientTransport transport, LongSupplier ticks) {
        this.companion = companion;
        this.lane = lane;
        this.transport = transport;
        this.ticks = ticks;
    }

    @Override
    public void execute(String callId, Invocation invocation, Consumer<String> done, Runnable sent) {
        ClientTransport.Request request = new ClientTransport.Request(
            this.companion,
            callId,
            invocation.function(),
            invocation.args());
        this.lane.post(() -> {
            synchronized (this) {
                if (this.closed) {
                    return;
                }
                this.pending.put(
                    callId,
                    new Pending(this.ticks.getAsLong() + ProgramLimits.CLIENT_ANSWER_TICKS, invocation, done));
            }
            this.transport.request(request, reply -> answered(callId, reply));
            sent.run();
        });
    }

    void expire() {
        long now = this.ticks.getAsLong();
        Map<String, Pending> due = new LinkedHashMap<>();
        synchronized (this) {
            this.pending.entrySet().removeIf(entry -> {
                boolean over = entry.getValue().deadline() <= now;
                if (over) {
                    due.put(entry.getKey(), entry.getValue());
                }
                return over;
            });
        }
        due.forEach((callId, waiting) -> {
            this.transport.cancel(callId);
            waiting.done().accept(timedOut(waiting.invocation()));
        });
    }

    void close() {
        List<String> ids;
        synchronized (this) {
            this.closed = true;
            ids = new ArrayList<>(this.pending.keySet());
            this.pending.clear();
        }
        ids.forEach(this.transport::cancel);
    }

    private void answered(String callId, String reply) {
        Pending waiting;
        synchronized (this) {
            waiting = this.pending.remove(callId);
        }
        if (waiting != null) {
            waiting.done().accept(reply);
        }
    }

    private static String timedOut(Invocation invocation) {
        return ApiReply.error(
            ErrorKind.TIMEOUT,
            "your owner's client did not answer " + invocation.function()
                + " within " + ProgramLimits.CLIENT_ANSWER_TICKS / 20 + " seconds. A client function only reads, "
                + "so the same call is safe to run again.",
            Dispatcher.lua(invocation),
            null).toString();
    }
}
