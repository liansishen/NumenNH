package com.liansishen.numen.api.program;

import java.util.UUID;
import java.util.function.Consumer;

import com.liansishen.numen.api.agent.loop.Program;

/**
 * 工具口把她的 Lua 程序交给谁去跑。
 */
public interface ProgramHost {

    void run(UUID companion, String programId, String code, String description, Runnable accepted,
        Consumer<Program.Outcome> ended);

    void cutOff(UUID companion, String programId, boolean stopBody);

    void stopBody(UUID companion);

    void lost();
}
