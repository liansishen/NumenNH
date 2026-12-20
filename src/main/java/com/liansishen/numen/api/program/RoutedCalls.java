package com.liansishen.numen.api.program;

import java.util.function.Consumer;

import com.liansishen.numen.api.sdk.Dispatcher;
import com.liansishen.numen.script.Invocation;

/**
 * 按函数在哪一端执行，把调用交给服务端或客户端执行口。
 */
final class RoutedCalls implements ProgramCalls {

    private final ProgramCalls server;
    private final ProgramCalls client;

    RoutedCalls(ProgramCalls server, ProgramCalls client) {
        this.server = server;
        this.client = client;
    }

    @Override
    public void execute(String callId, Invocation invocation, Consumer<String> done, Runnable sent) {
        (Dispatcher.runsOnServer(invocation) ? this.server : this.client).execute(callId, invocation, done, sent);
    }
}
