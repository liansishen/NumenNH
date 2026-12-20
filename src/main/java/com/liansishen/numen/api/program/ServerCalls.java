package com.liansishen.numen.api.program;

import java.util.UUID;
import java.util.function.Consumer;

import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.sdk.ApiFunction;
import com.liansishen.numen.api.sdk.ApiRegistry;
import com.liansishen.numen.api.sdk.Dispatcher;
import com.liansishen.numen.script.ApiReply;
import com.liansishen.numen.script.Invocation;
import com.liansishen.numen.script.ScriptCatalog;

/**
 * 服务端函数在进程内执行：排进这段程序的车道，主线程轮到时执行。
 */
final class ServerCalls implements ProgramCalls {

    private final NumenPlayer her;
    private final UUID companion;
    private final MainQueue.Lane lane;
    private final Consumer<String> accepted;

    ServerCalls(NumenPlayer her, UUID companion, MainQueue.Lane lane, Consumer<String> accepted) {
        this.her = her;
        this.companion = companion;
        this.lane = lane;
        this.accepted = accepted;
    }

    @Override
    public void execute(String callId, Invocation invocation, Consumer<String> done, Runnable sent) {
        ApiFunction fn = ApiRegistry.function(invocation.function());
        boolean job = fn != null && fn.kind() == ScriptCatalog.Kind.JOB;
        Consumer<String> landed = !job ? done : reply -> {
            ApiReply.Parsed parsed = ApiReply.parse(reply);
            if (parsed.ok() && parsed.job() != null) {
                this.accepted.accept(parsed.job());
            }
            done.accept(reply);
        };
        this.lane.post(() -> {
            Dispatcher.serve(invocation.function(), invocation.args(), this.her, this.companion, callId, landed);
            sent.run();
        });
    }
}
