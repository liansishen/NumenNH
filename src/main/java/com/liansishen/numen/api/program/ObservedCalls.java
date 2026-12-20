package com.liansishen.numen.api.program;

import java.util.function.Consumer;

import com.liansishen.numen.script.Invocation;

/**
 * 套在执行口外面，把每次调用的派出、交出、回来报给 {@link CallObserver}。
 */
final class ObservedCalls implements ProgramCalls {

    private final ProgramCalls inner;
    private final CallObserver observer;

    ObservedCalls(ProgramCalls inner, CallObserver observer) {
        this.inner = inner;
        this.observer = observer;
    }

    @Override
    public void execute(String callId, Invocation invocation, Consumer<String> done, Runnable sent) {
        this.observer.dispatched(callId, invocation);
        this.inner.execute(callId, invocation, reply -> {
            this.observer.replied(callId, reply);
            done.accept(reply);
        }, () -> {
            this.observer.sent(callId);
            sent.run();
        });
    }
}
