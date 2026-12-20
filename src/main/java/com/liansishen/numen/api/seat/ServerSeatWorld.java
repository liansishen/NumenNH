package com.liansishen.numen.api.seat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.agent.request.TaskReport;
import com.liansishen.numen.api.compat.ServerMainThread;
import com.liansishen.numen.api.contact.Roster;
import com.liansishen.numen.api.database.WorldDatabase;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.entity.CompanionRegistry;
import com.liansishen.numen.api.entity.Companions;
import com.liansishen.numen.api.owner.Presence;
import com.liansishen.numen.api.program.ClientTransport;
import com.liansishen.numen.api.program.LocalPrograms;
import com.liansishen.numen.api.program.ProgramRunner;
import com.liansishen.numen.api.scene.SceneReply;
import com.liansishen.numen.api.scene.SceneRequest;
import com.liansishen.numen.api.scene.SceneService;
import com.liansishen.numen.api.task.Timers;
import com.liansishen.numen.shaded.gson.JsonObject;

final class ServerSeatWorld implements SeatWorld {

    private volatile MinecraftServer server;
    private volatile LocalPrograms programs;
    private volatile BodyReports reports;

    void start(MinecraftServer server, ClientTransport transport) {
        this.programs = new LocalPrograms(server, transport);
        this.reports = new BodyReports(server);
        this.server = server;
    }

    void stop() {
        this.server = null;
        this.programs = null;
        this.reports = null;
    }

    private MinecraftServer running() {
        MinecraftServer running = server;
        if (running == null) {
            throw new IllegalStateException("no server is running");
        }
        return running;
    }

    @Override
    public Executor main() {
        return task -> ServerMainThread.execute(running(), task);
    }

    @Override
    public boolean mayOpen(UUID player, UUID companion) {
        CompanionRegistry.Entry entry = CompanionRegistry.get(running()).find(companion);
        return entry != null && entry.owner().equals(player) && Presence.hasClient(player);
    }

    @Override
    public Timers timers() {
        return Timers.of(running());
    }

    @Override
    public SeatState state(UUID companion) {
        return reports.state(companion);
    }

    void task(UUID companion, TaskReport report) {
        BodyReports mine = reports;
        if (mine != null) {
            mine.task(companion, report);
        }
    }

    void forget(UUID companion) {
        BodyReports mine = reports;
        if (mine != null) {
            mine.forget(companion);
        }
    }

    @Override
    public void occupancyChanged(UUID companion) {
        CompanionRegistry.Entry entry = CompanionRegistry.get(running()).find(companion);
        if (entry != null) {
            Companions.reconcile(running(), entry.owner());
        }
    }

    @Override
    public long gameTime() {
        return running().worldServerForDimension(0).getTotalWorldTime();
    }

    @Override
    public long dayTime() {
        return running().worldServerForDimension(0).getWorldTime();
    }

    @Override
    public ProgramRunner programs() {
        return programs;
    }

    @Override
    public boolean owns(UUID companion, UUID person) {
        return Companions.owns(running(), person, companion);
    }

    @Override
    public JsonObject catalog(UUID companion) {
        return SeatCatalog.of(companion);
    }

    @Override
    public Roster roster(Map<UUID, String> people) {
        CompanionRegistry registry = CompanionRegistry.get(running());
        Map<UUID, UUID> owners = new HashMap<>();
        Map<UUID, String> names = new HashMap<>(people);
        for (UUID uuid : registry.all()) {
            CompanionRegistry.Entry entry = registry.find(uuid);
            owners.put(uuid, entry.owner());
            names.put(uuid, entry.name());
        }
        return new Roster(owners, names);
    }

    @Override
    public SceneReply scene(UUID companion, SceneRequest request) {
        return SceneService.answer(running(), companion, request);
    }

    @Override
    public Database database() {
        return WorldDatabase.of(running());
    }
}
