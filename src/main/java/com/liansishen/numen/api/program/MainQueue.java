package com.liansishen.numen.api.program;

import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.LongSupplier;

/**
 * 程序的服务端调用排队等服务端主线程的地方。
 */
public final class MainQueue {

    public static final class Lane {

        private final Queue<Runnable> tasks = new ConcurrentLinkedQueue<>();
        private volatile boolean closed;

        private Lane() {}

        public void post(Runnable task) {
            this.tasks.add(task);
        }

        public void close() {
            this.closed = true;
        }

        public boolean finished() {
            return this.closed && this.tasks.isEmpty();
        }
    }

    @FunctionalInterface
    public interface Meter {

        long run(Runnable task);
    }

    private final List<Lane> lanes = new CopyOnWriteArrayList<>();
    private volatile Meter meter;
    private int turn;

    public MainQueue() {
        this(System::nanoTime);
    }

    MainQueue(LongSupplier nanos) {
        this.meter = task -> {
            long began = nanos.getAsLong();
            task.run();
            return nanos.getAsLong() - began;
        };
    }

    public void meter(Meter meter) {
        this.meter = meter;
    }

    public Lane lane() {
        Lane lane = new Lane();
        this.lanes.add(lane);
        return lane;
    }

    public void drain(long allNanos, long eachNanos) {
        List<Lane> snapshot = List.copyOf(this.lanes);
        if (snapshot.isEmpty()) {
            return;
        }
        int[] queued = new int[snapshot.size()];
        for (int i = 0; i < queued.length; i++) {
            queued[i] = snapshot.get(i).tasks.size();
        }
        int first = this.turn++ % snapshot.size();
        long spentAll = 0;
        for (int i = 0; i < snapshot.size(); i++) {
            int at = (first + i) % snapshot.size();
            Lane lane = snapshot.get(at);
            long spent = 0;
            for (int left = queued[at]; left > 0 && spentAll < allNanos && spent < eachNanos; left--) {
                Runnable task = lane.tasks.poll();
                if (task == null) {
                    break;
                }
                long took = this.meter.run(task);
                spent += took;
                spentAll += took;
            }
            retire(lane);
        }
    }

    public int drain(Lane lane) {
        int ran = 0;
        for (int left = lane.tasks.size(); left > 0; left--) {
            Runnable task = lane.tasks.poll();
            if (task == null) {
                break;
            }
            task.run();
            ran++;
        }
        retire(lane);
        return ran;
    }

    public int drainAll() {
        int ran = 0;
        boolean any = true;
        while (any) {
            any = false;
            for (Lane lane : List.copyOf(this.lanes)) {
                Runnable task;
                while ((task = lane.tasks.poll()) != null) {
                    task.run();
                    ran++;
                    any = true;
                }
                retire(lane);
            }
        }
        return ran;
    }

    public void clear() {
        this.lanes.clear();
    }

    private void retire(Lane lane) {
        if (lane.finished()) {
            this.lanes.remove(lane);
        }
    }
}
