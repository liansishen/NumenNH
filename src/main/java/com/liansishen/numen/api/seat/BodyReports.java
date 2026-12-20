package com.liansishen.numen.api.seat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.agent.request.BodySnapshot;
import com.liansishen.numen.api.agent.request.Nearby;
import com.liansishen.numen.api.agent.request.RuntimeState;
import com.liansishen.numen.api.agent.request.TaskReport;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.network.payload.RequestStatePayload;
import com.liansishen.numen.api.program.ServerPrograms;
import com.liansishen.numen.api.text.ServerLang;

final class BodyReports {

    private static final class Report {

        final RuntimeState runtime;
        TaskReport task = TaskReport.none();

        Report(RuntimeState runtime) {
            this.runtime = runtime;
        }
    }

    private final MinecraftServer server;
    private final Map<UUID, Report> reports = new ConcurrentHashMap<>();

    BodyReports(MinecraftServer server) {
        this.server = server;
    }

    void task(UUID companion, TaskReport report) {
        Report mine = of(companion);
        mine.task = report;
        mine.runtime.onCurrentTask(report);
    }

    void forget(UUID companion) {
        reports.remove(companion);
    }

    SeatState state(UUID companion) {
        Report mine = of(companion);
        TaskReport task = mine.task;
        BodyTask doing = task.isIdle() ? null
            : new BodyTask(task.taskId(), task.tool(), task.standing(), task.activity().key(), task.activity().args());
        return new SeatState(
            mine.runtime.xml(),
            doing,
            server.worldServerForDimension(0).getTotalWorldTime(),
            server.worldServerForDimension(0).getWorldTime());
    }

    private Report of(UUID companion) {
        return reports.computeIfAbsent(companion, id -> new Report(new RuntimeState(
            id,
            () -> NumenPlayer.findByUuid(server, id),
            () -> {
                NumenPlayer body = NumenPlayer.findByUuid(server, id);
                return body == null ? null
                    : BodySnapshot.of(RequestStatePayload.snapshot(body), System.currentTimeMillis())
                        .withNearby(Nearby.of(body));
            },
            () -> {
                NumenPlayer body = NumenPlayer.findByUuid(server, id);
                EntityPlayerMP owner = body == null ? null : body.resolveOwnerPlayer();
                return owner == null ? null : ServerLang.languageName(ServerLang.localeOf(owner));
            },
            () -> server.worldServerForDimension(0).getWorldTime(),
            () -> ServerPrograms.view(id))));
    }
}
