package com.dwinovo.numen.api.program;

import java.util.function.Consumer;

import com.dwinovo.numen.api.agent.inbox.EventQueue;
import com.dwinovo.numen.api.agent.loop.Program;
import com.dwinovo.numen.api.compat.ServerMainThread;
import com.dwinovo.numen.api.entity.NumenPlayer;
import com.dwinovo.numen.api.event.NumenEvents;
import com.dwinovo.numen.api.script.Modules;
import com.dwinovo.numen.api.sdk.ApiRegistry;
import com.dwinovo.numen.api.sdk.Dispatcher;
import com.dwinovo.numen.script.Invocation;
import com.dwinovo.numen.script.ScriptCall;
import com.dwinovo.numen.script.ScriptCatalog;
import com.dwinovo.numen.script.ScriptRun;

/**
 * 一段在服务端跑的程序要的几样东西（{@link Program.Port}）。
 */
final class ProgramPort implements Program.Port {

    private final NumenPlayer her;
    private final Modules modules;
    private final ProgramCalls calls;

    ProgramPort(NumenPlayer her, Modules modules, ProgramCalls calls) {
        this.her = her;
        this.modules = modules;
        this.calls = calls;
    }

    @Override
    public ScriptCatalog catalog() {
        return ApiRegistry.catalog(this.modules);
    }

    @Override
    public Invocation invocation(ScriptRun.Call call) {
        return Dispatcher.invocation(call);
    }

    @Override
    public void dispatch(String callId, Invocation invocation, Consumer<String> done) {
        this.calls.execute(callId, invocation, done, () -> {});
    }

    @Override
    public ScriptCall.Finish finish(EventQueue.Entry entry) {
        return NumenEvents.finishOf(entry);
    }

    @Override
    public void forward(EventQueue.Entry entry) {
        if (this.her != null && this.her.mcServer != null) {
            ServerMainThread.execute(this.her.mcServer, () -> NumenEvents.deliver(this.her, entry));
        }
    }

    @Override
    public long now() {
        return System.currentTimeMillis();
    }
}
