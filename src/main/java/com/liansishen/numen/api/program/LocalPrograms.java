package com.liansishen.numen.api.program;

import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.CompanionEvent;
import com.liansishen.numen.api.agent.loop.Program;
import com.liansishen.numen.api.entity.CompanionEvents;
import com.liansishen.numen.api.entity.CompanionRegistry;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.network.OwnedBody;
import com.liansishen.numen.api.script.Modules;
import com.liansishen.numen.api.task.CompanionTickDispatcher;

/**
 * 座位送来的程序交给服务端的 {@link ServerPrograms}。
 */
public final class LocalPrograms implements ProgramRunner {

    private final MinecraftServer server;
    private final ClientTransport transport;

    public LocalPrograms(MinecraftServer server, ClientTransport transport) {
        this.server = server;
        this.transport = transport;
    }

    @Override
    public void run(UUID companion, String programId, String code, String description, Modules modules,
        Runnable accepted, Consumer<Program.Outcome> ended) {
        CompanionRegistry.Entry entry = CompanionRegistry.get(this.server).find(companion);
        if (entry == null) {
            ended.accept(Program.Outcome.refused("companion not found (never summoned, or its data is gone)"));
            return;
        }
        NumenPlayer her = OwnedBody.of(
            this.server,
            entry.owner(),
            companion,
            message -> ended.accept(Program.Outcome.refused(message)));
        if (her == null) {
            return;
        }
        ServerPrograms.run(
            her,
            companion,
            entry.owner(),
            new ServerPrograms.Request(programId, code, description, modules, true),
            this.transport,
            CallObserver.NONE,
            accepted,
            ended);
    }

    @Override
    public void cutOff(UUID companion, String programId, boolean stopBody) {
        ServerPrograms.cutOff(companion, programId, stopBody);
    }

    @Override
    public void stopBody(UUID companion) {
        NumenPlayer her = NumenPlayer.findByUuid(this.server, companion);
        if (her != null) {
            CompanionTickDispatcher.cancelFor(her);
            CompanionEvents.fire(CompanionEvent.ABORT, companion);
        }
    }
}
