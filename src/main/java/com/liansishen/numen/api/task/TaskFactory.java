package com.liansishen.numen.api.task;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.liansishen.numen.api.agent.scope.Handle;
import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * Maps a queued {@link TaskRecord} to the {@link Task} that runs it on the player body.
 */
public final class TaskFactory {

    @FunctionalInterface
    public interface Runner<R extends TaskRecord<?>> {

        Task create(NumenPlayer player, R record);
    }

    private static final Map<Class<? extends TaskRecord<?>>, Runner<? extends TaskRecord<?>>> RUNNERS = new ConcurrentHashMap<>();

    private TaskFactory() {}

    public static <R extends TaskRecord<?>> Handle register(Class<R> type, Runner<R> runner) {
        RUNNERS.put(type, runner);
        return Handle.once(() -> {
            boolean[] removed = { false };
            RUNNERS.computeIfPresent(type, (key, current) -> {
                removed[0] = current == runner;
                return removed[0] ? null : current;
            });
            if (removed[0]) {
                CompanionTickDispatcher.cancelOfType(type);
            }
        });
    }

    public static int size() {
        return RUNNERS.size();
    }

    @SuppressWarnings("unchecked")
    public static Task create(NumenPlayer player, TaskRecord<?> record) {
        Runner<TaskRecord<?>> runner = (Runner<TaskRecord<?>>) RUNNERS.get(record.getClass());
        return runner != null ? runner.create(player, record) : new UnsupportedTask(record);
    }
}
