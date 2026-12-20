package com.liansishen.numen.api.task;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.data.ModLanguageData;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.program.ServerPrograms;
import com.liansishen.numen.api.records.TimerBook;
import com.liansishen.numen.api.sdk.Call;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Example;
import com.liansishen.numen.api.sdk.Fn;
import com.liansishen.numen.api.sdk.Note;
import com.liansishen.numen.api.sdk.Omitted;
import com.liansishen.numen.api.sdk.SeeAlso;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * 她派出去的东西：身体活、服务端程序、提醒定时器。
 */
public final class TaskApi {

    private static final int MAX_REASON_LENGTH = 200;
    private static final int DEFAULT_AFTER_S = 60;

    private TaskApi() {}

    public record Timer(String timerId,
        @Doc("Seconds of world time until it fires.") int remainingS,
        String reason) {}

    public record RunningProgram(@Doc("Its id, like p3a9f1c.") String programId,
        @Doc("The line you wrote for it.") String description,
        long elapsedS,
        @Doc("API calls it has made so far.") int calls) {}

    public record Status(@Doc("The background task, when there is one.") Optional<String> taskId,
        @Doc("Its full name, like minecraft.walk.") Optional<String> task,
        Optional<State> state,
        Optional<Long> elapsedS,
        Optional<Long> budgetLeftS,
        @Doc("Your programs that are running, oldest first.") List<RunningProgram> programs,
        @Doc("Your pending timers.") List<Timer> timers) {}

    public enum State {
        RUNNING,
        QUEUED
    }

    @Fn("What you have in flight: the background task, your running programs and your pending timers.")
    @Example("numen.tasks()")
    @Note("Instant and read-only; it does not touch your body.")
    @Note("Usually not needed: a program waits for each task it starts, a task left running when a program stopped "
        + "ends with a task_finished event, and a timer fires on its own.")
    @SeeAlso("numen.stop")
    public static Status tasks(ServerCall call) {
        NumenPlayer companion = call.her();
        long now = companion.worldObj.getTotalWorldTime();
        TaskRecord<?> rec = CompanionTickDispatcher.currentTaskFor(companion.getUniqueID());
        List<Timer> timers = timers(companion, now);
        List<RunningProgram> programs = programs(companion);
        if (rec == null) {
            return new Status(
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                programs,
                timers);
        }
        long elapsedS = rec.getStartedGameTime() >= 0 ? (now - rec.getStartedGameTime()) / 20 : 0;
        long budgetLeftS = Math.max(0, rec.getDeadlineGameTime() - now) / 20;
        return new Status(
            Optional.of(rec.publicId()),
            Optional.of(rec.getToolName()),
            Optional.of(rec.getState() == TaskState.RUNNING ? State.RUNNING : State.QUEUED),
            Optional.of(elapsedS),
            Optional.of(budgetLeftS),
            programs,
            timers);
    }

    public record Stop(@Doc("What to stop: a program (p3a9f1c), a task (t42) or a timer (tm3f9a1c).")
    @Omitted("stop the background task, whatever it is") Optional<String> id) {}

    public record Stopped(@Doc("The task it stopped.") Optional<String> taskId,
        @Doc("The timer it cancelled.") Optional<String> timerId,
        @Doc("The program it stopped.") Optional<String> programId) {}

    @Fn("Stop the background task, or a program, task or timer by its id.")
    @Example("numen.stop()")
    @Example("numen.stop({id = \"p3a9f1c\"})")
    @Example("numen.stop({id = \"tm3f9a1c\"})")
    @Note("Instant; does not ask your owner. With no id it stops the background task (the one <current_task> "
        + "shows) so the body frees up; the program waiting for it gets an interrupted error there, and a task no "
        + "program waits for reports as a task_finished event with status=stopped.")
    @Note("With a program id it stops that program at once, together with the body job it is waiting on; the program's "
        + "receipt says where it stopped (it arrives as a program_ended event when nobody waits for it). A job a "
        + "program started and left running when it ended is stopped with its own id.")
    @Note("When nothing matches it fails and lists what is running and pending.")
    @SeeAlso("numen.tasks")
    public static Stopped stop(ServerCall call, Stop args) {
        NumenPlayer companion = call.her();
        String wanted = args.id().map(String::strip).filter(s -> !s.isEmpty()).orElse(null);
        MinecraftServer server = companion.mcServer;
        long now = companion.worldObj.getTotalWorldTime();
        TaskRecord<?> active = CompanionTickDispatcher.currentTaskFor(companion.getUniqueID());
        if (wanted != null && server != null && Timers.of(server).cancel(companion.getUniqueID(), wanted)) {
            return new Stopped(Optional.empty(), Optional.of(wanted), Optional.empty());
        }
        if (wanted != null) {
            ServerPrograms.Stopped program = ServerPrograms.stop(companion, wanted, TaskRecord.StopCause.TASK_STOP);
            if (program != null) {
                return new Stopped(Optional.ofNullable(program.job()), Optional.empty(), Optional.of(wanted));
            }
        }
        if (active == null || (wanted != null && !wanted.equals(active.publicId()))) {
            String body = active == null ? "your body is idle"
                : "your body runs " + active.publicId() + " (" + active.describe() + ")";
            throw new ApiError(
                ErrorKind.NOT_FOUND,
                (wanted == null ? "there is no background task to stop" : "there is no " + wanted)
                    + "; now: " + body + "; programs: " + summarizePrograms(programs(companion))
                    + "; timers: " + summarize(timers(companion, now)),
                Call.of("numen.tasks"));
        }
        CompanionTickDispatcher.stopActive(companion, TaskRecord.StopCause.TASK_STOP);
        return new Stopped(Optional.of(active.publicId()), Optional.empty(), Optional.empty());
    }

    public record SetTimer(@Doc("What to look at or decide when it fires. The owner sees this too, so name the "
        + "thing: \"collect the iron from the furnace\" beats \"check back\".") String reason,
        @Doc("Delay in world-time seconds (" + Timers.MIN_SECONDS + "-" + Timers.MAX_SECONDS
            + "; out-of-range values are clamped).") @Omitted("remind you in " + DEFAULT_AFTER_S
                + " seconds") Optional<Integer> after) {}

    @Fn("Set a one-shot reminder that fires after a delay in world time.")
    @Example("numen.timer(\"collect the iron from the furnace\", {after = 300})")
    @Note("Returns at once and never occupies your body; your owner is told when and why.")
    @Note("For what the world will not announce on its own: a furnace finishing, crops growing, daybreak. When it "
        + "fires, look: the reminder is not proof the thing happened.")
    @Note("It only reminds you. Work you dispatched reports its own end (to the program waiting for it, or as a "
        + "task_finished event); don't set a timer to watch it.")
    @Note("At most " + Timers.MAX_PER_COMPANION + " pending. World time stops while a single-player world is paused.")
    @SeeAlso({ "numen.tasks", "numen.stop" })
    public static Timer timer(ServerCall call, SetTimer args) {
        NumenPlayer companion = call.her();
        String reason = args.reason().strip();
        if (reason.isEmpty()) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "reason is empty: when it fires you tell from it why you set it",
                null);
        }
        if (reason.length() > MAX_REASON_LENGTH) {
            reason = reason.substring(0, MAX_REASON_LENGTH);
        }
        MinecraftServer server = companion.mcServer;
        int seconds = Timers.clampSeconds(args.after().orElse(DEFAULT_AFTER_S));
        Timers registry = Timers.of(server);
        long now = server.worldServerForDimension(0).getTotalWorldTime();
        TimerBook.Timer timer = registry.set(companion.getUniqueID(), now, seconds, reason);
        if (timer == null) {
            List<Timer> pending = timers(companion, now);
            throw new ApiError(
                ErrorKind.FAILED,
                Timers.MAX_PER_COMPANION + " timers are pending already; stop one first: " + summarize(pending),
                Call.of("numen.stop", Map.of("id", pending.get(0).timerId())),
                Map.of("timers", pending));
        }
        announceToOwner(companion, seconds, reason);
        return new Timer(timer.id(), seconds, reason);
    }

    private static void announceToOwner(NumenPlayer companion, int seconds, String reason) {
        EntityPlayerMP owner = companion.resolveOwnerPlayer();
        if (owner != null) {
            owner.addChatMessage(
                McText.translatable(ModLanguageData.Keys.NOTICE_TIMER, companion.func_145748_c_(), seconds, reason));
        }
    }

    private static List<Timer> timers(NumenPlayer companion, long now) {
        MinecraftServer server = companion.mcServer;
        if (server == null) {
            return List.of();
        }
        return Timers.of(server).list(companion.getUniqueID()).stream()
            .map(t -> new Timer(t.id(), (int) Timers.remainingSeconds(t, now), t.words()))
            .toList();
    }

    private static List<RunningProgram> programs(NumenPlayer companion) {
        long now = System.currentTimeMillis();
        return ServerPrograms.view(companion.getUniqueID()).stream()
            .map(p -> new RunningProgram(p.programId(), p.description(), Math.max(0, now - p.sinceMs()) / 1000,
                p.calls()))
            .toList();
    }

    private static String summarizePrograms(List<RunningProgram> programs) {
        return programs.isEmpty() ? "none"
            : programs.stream()
                .map(p -> p.programId() + " (" + p.description() + ")")
                .collect(Collectors.joining("; "));
    }

    private static String summarize(List<Timer> timers) {
        if (timers.isEmpty()) {
            return "none";
        }
        StringBuilder sb = new StringBuilder();
        for (Timer t : timers) {
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(t.timerId()).append(" in ").append(t.remainingS()).append(" s: ").append(t.reason());
        }
        return sb.toString();
    }
}
