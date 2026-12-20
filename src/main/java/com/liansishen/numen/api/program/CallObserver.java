package com.liansishen.numen.api.program;

import com.liansishen.numen.api.agent.loop.Program;
import com.liansishen.numen.script.Invocation;

/**
 * 看着一段程序的每次调用派出去、回来。
 */
public interface CallObserver {

    default void dispatched(String callId, Invocation invocation) {}

    default void sent(String callId) {}

    default void replied(String callId, String reply) {}

    default void ended(Program.Outcome outcome) {}

    CallObserver NONE = new CallObserver() {};
}
