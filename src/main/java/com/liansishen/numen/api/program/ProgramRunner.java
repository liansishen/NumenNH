package com.liansishen.numen.api.program;

import java.util.UUID;
import java.util.function.Consumer;

import com.liansishen.numen.api.agent.loop.Program;
import com.liansishen.numen.api.script.Modules;

/**
 * 座位把主人客户端的大脑送来的程序交给谁去跑：身体所在的服务端。
 */
public interface ProgramRunner {

    void run(UUID companion, String programId, String code, String description, Modules modules, Runnable accepted,
        Consumer<Program.Outcome> ended);

    void cutOff(UUID companion, String programId, boolean stopBody);

    void stopBody(UUID companion);
}
