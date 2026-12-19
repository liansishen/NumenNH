package com.dwinovo.numen.api.program;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import com.dwinovo.numen.api.Constants;
import com.dwinovo.numen.api.Internal;
import com.dwinovo.numen.api.agent.inbox.EventQueue;
import com.dwinovo.numen.api.agent.loop.Program;
import com.dwinovo.numen.api.entity.NumenPlayer;
import com.dwinovo.numen.api.event.NumenEvents;
import com.dwinovo.numen.api.platform.ServerLifecycle;
import com.dwinovo.numen.api.script.Modules;
import com.dwinovo.numen.api.store.SerialExecutor;
import com.dwinovo.numen.api.task.CompanionTickDispatcher;
import com.dwinovo.numen.api.task.TaskRecord;
import com.dwinovo.numen.script.ScriptCall;

/**
 * 在服务端跑她的 Lua 程序的<b>唯一入口</b>。
 */
@Internal
public final class ServerPrograms {

    /** 内置运行态视图，避免节点 1.3A 反向依赖 1.3B {@code RuntimeState}。 */
    public record RunningProgram(String programId, String description, long sinceMs, int calls, String claimedTask) {}

    private static final class Running {

        final UUID companion;
        final UUID owner;
        final String programId;
        final String description;
        final boolean reportsToModel;
        final long startedMs = System.currentTimeMillis();
        final MainQueue.Lane lane;
        final ClientCalls client;
        Program program;
        volatile String job;

        Running(UUID companion, UUID owner, String programId, String description, boolean reportsToModel,
            MainQueue.Lane lane, ClientCalls client) {
            this.companion = companion;
            this.owner = owner;
            this.programId = programId;
            this.description = description;
            this.reportsToModel = reportsToModel;
            this.lane = lane;
            this.client = client;
        }

        String claimedTask() {
            return this.reportsToModel ? this.job : null;
        }
    }

    public record Request(String programId, String code, String description, Modules modules,
        boolean reportsToModel) {}

    public record Stopped(String programId, String job) {}

    private static final MainQueue QUEUE = new MainQueue();
    private static final Map<UUID, List<Running>> RUNNING = new ConcurrentHashMap<>();
    private static final Map<UUID, List<MainQueue.Lane>> LANES = new ConcurrentHashMap<>();
    private static final Executor THREADS = Executors.newVirtualThreadPerTaskExecutor();
    private static volatile long ticks;

    static {
        NumenEvents.watch(ServerPrograms::watch);
        ServerLifecycle.onStopped(ServerPrograms::dropAll);
    }

    private ServerPrograms() {}

    public static void run(NumenPlayer her, UUID companion, UUID owner, Request request, ClientTransport transport,
        CallObserver observer, Runnable accepted, Consumer<Program.Outcome> ended) {
        String refused;
        synchronized (RUNNING) {
            if (find(companion, request.programId()) != null) {
                throw new IllegalStateException(
                    "program " + request.programId() + " of " + companion + " is already running");
            }
            refused = admit(owner);
            if (refused == null) {
                begin(her, companion, owner, request, transport, observer, ended);
            }
        }
        if (refused != null) {
            ended.accept(Program.Outcome.refused(refused));
            return;
        }
        accepted.run();
    }

    private static void begin(NumenPlayer her, UUID companion, UUID owner, Request request, ClientTransport transport,
        CallObserver observer, Consumer<Program.Outcome> ended) {
        MainQueue.Lane lane = QUEUE.lane();
        ClientCalls client = new ClientCalls(companion, lane, transport, () -> ticks);
        Running running = new Running(
            companion,
            owner,
            request.programId(),
            request.description(),
            request.reportsToModel(),
            lane,
            client);
        ProgramCalls calls = new ObservedCalls(
            new RoutedCalls(new ServerCalls(her, companion, lane, task -> running.job = task), client),
            observer);
        Constants.LOG.info(
            "[numen-program] {} runs {} on the server for {} ({} chars)",
            companion,
            request.programId(),
            owner,
            request.code().length());
        running.program = new Program(
            request.programId(),
            request.code(),
            new ProgramPort(her, request.modules(), calls),
            new SerialExecutor(THREADS),
            outcome -> {
                client.close();
                synchronized (RUNNING) {
                    lane.post(() -> {
                        observer.ended(outcome);
                        ended.accept(outcome);
                    });
                    lane.close();
                    RUNNING.computeIfPresent(companion, (id, mine) -> {
                        mine.remove(running);
                        return mine.isEmpty() ? null : mine;
                    });
                }
            });
        RUNNING.computeIfAbsent(companion, id -> new CopyOnWriteArrayList<>()).add(running);
        LANES.compute(companion, (id, lanes) -> {
            List<MainQueue.Lane> kept = lanes == null ? new CopyOnWriteArrayList<>() : lanes;
            kept.removeIf(MainQueue.Lane::finished);
            kept.add(lane);
            return kept;
        });
        running.program.start();
    }

    public static void launch(NumenPlayer her, String tag, String code, ClientTransport transport,
        Consumer<String> receipt) {
        UUID owner = her.getOwnerUuid() != null ? her.getOwnerUuid() : her.getUniqueID();
        run(
            her,
            her.getUniqueID(),
            owner,
            new Request(Program.newId(), code, tag, Modules.of(her.getUniqueID()), false),
            transport,
            CallObserver.NONE,
            () -> {},
            outcome -> receipt.accept(outcome.receipt()));
    }

    private static String admit(UUID owner) {
        long mine = RUNNING.values().stream().flatMap(List::stream).filter(r -> r.owner.equals(owner)).count();
        if (mine >= ProgramLimits.PER_OWNER) {
            return mine + " programs of yours are running on the server, the most one owner may have at a time ("
                + ProgramLimits.PER_OWNER + "); wait for one to end";
        }
        if (RUNNING.values().stream().mapToInt(List::size).sum() >= ProgramLimits.SERVER_WIDE) {
            return "the server is running as many programs as it allows (" + ProgramLimits.SERVER_WIDE
                + "); try again in a moment";
        }
        return null;
    }

    private static Running find(UUID companion, String programId) {
        List<Running> mine = RUNNING.get(companion);
        return mine == null ? null : mine.stream().filter(r -> r.programId.equals(programId)).findFirst().orElse(null);
    }

    private static boolean watch(UUID companion, EventQueue.Entry entry) {
        List<Running> mine = RUNNING.get(companion);
        ScriptCall.Finish finish = mine == null ? null : NumenEvents.finishOf(entry);
        if (finish == null) {
            return false;
        }
        for (Running running : mine) {
            if (finish.task().equals(running.claimedTask())) {
                running.job = null;
                running.program.taskFinished(entry);
                return true;
            }
        }
        return false;
    }

    public static void tick() {
        ticks++;
        QUEUE.drain(ProgramLimits.TICK_NANOS_ALL, ProgramLimits.TICK_NANOS_PER_PROGRAM);
        RUNNING.values().forEach(mine -> mine.forEach(r -> r.client.expire()));
    }

    public static int pump() {
        return QUEUE.drainAll();
    }

    public static int pump(UUID companion) {
        List<MainQueue.Lane> lanes = LANES.get(companion);
        if (lanes == null) {
            return 0;
        }
        int ran = 0;
        for (MainQueue.Lane lane : lanes) {
            ran += QUEUE.drain(lane);
        }
        return ran;
    }

    public static void meter(MainQueue.Meter meter) {
        QUEUE.meter(meter);
    }

    public static boolean idle(UUID companion) {
        synchronized (RUNNING) {
            List<Running> mine = RUNNING.get(companion);
            return mine == null || mine.stream().allMatch(r -> r.program.idle());
        }
    }

    public static String busy() {
        List<UUID> computing;
        synchronized (RUNNING) {
            computing = RUNNING.values().stream()
                .flatMap(List::stream)
                .filter(r -> !r.program.idle())
                .map(r -> r.companion)
                .distinct()
                .toList();
        }
        return computing.isEmpty() ? null : "programs still computing on " + computing;
    }

    public static boolean running(UUID companion) {
        synchronized (RUNNING) {
            return RUNNING.containsKey(companion);
        }
    }

    public static List<RunningProgram> view(UUID companion) {
        List<Running> mine = RUNNING.get(companion);
        return mine == null ? List.of()
            : mine.stream()
                .map(r -> new RunningProgram(r.programId, r.description, r.startedMs, r.program.calls(),
                    r.claimedTask()))
                .toList();
    }

    public static void cutOff(UUID companion, String programId, boolean stopBody) {
        Running running = find(companion, programId);
        if (running != null) {
            running.program.cancel(Program.CUT_OFF, stopBody);
        }
    }

    public static Stopped stop(NumenPlayer her, String programId, TaskRecord.StopCause cause) {
        Running running = find(her.getUniqueID(), programId);
        if (running == null) {
            return null;
        }
        TaskRecord<?> active = CompanionTickDispatcher.currentTaskFor(her.getUniqueID());
        String job = running.job;
        boolean stopBody = job != null && active != null && job.equals(active.publicId());
        if (stopBody) {
            CompanionTickDispatcher.stopActive(her, cause);
        }
        running.program.cancel(cause.words(), stopBody);
        return new Stopped(programId, stopBody ? job : null);
    }

    public static void stop(NumenPlayer her) {
        cancelAll(her.getUniqueID());
    }

    public static void ownerGone(UUID companion) {
        cancelAll(companion);
    }

    private static void cancelAll(UUID companion) {
        List<Running> mine = RUNNING.get(companion);
        if (mine != null) {
            mine.forEach(r -> r.program.cancel(Program.CUT_OFF, false));
        }
    }

    private static void dropAll() {
        Set.copyOf(RUNNING.keySet()).forEach(ServerPrograms::cancelAll);
        RUNNING.clear();
        LANES.clear();
        QUEUE.clear();
    }
}
