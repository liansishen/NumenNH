package com.liansishen.numen.api.program;

import java.util.function.Consumer;

import com.liansishen.numen.script.Invocation;

/**
 * 执行程序里的一次 API 调用。
 */
@FunctionalInterface
public interface ProgramCalls {

    void execute(String callId, Invocation invocation, Consumer<String> done, Runnable sent);
}
