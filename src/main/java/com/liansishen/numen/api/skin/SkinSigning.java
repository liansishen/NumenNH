package com.liansishen.numen.api.skin;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import com.liansishen.numen.api.Constants;

public final class SkinSigning implements AutoCloseable {

    public static final int MAX_PENDING = 5;
    static final int DEFAULT_WAIT_SECONDS = 30;
    static final int MAX_WAIT_SECONDS = 10 * 60;

    public record Request(String name, String variant, byte[] png) {}

    public record Outcome(SkinRef ref, SkinProfile skin, SkinError problem) {

        public boolean ok() {
            return problem == null;
        }
    }

    public interface Listener {

        default void queued(int position) {}

        default void waiting(int seconds) {}

        void done(Outcome outcome);
    }

    public enum State {
        QUEUED,
        SIGNING,
        WAITING
    }

    public record Pending(long id, String name, State state, int position) {}

    public interface Backend {

        MineSkinClient.Signed sign(byte[] png, String variant, String apiKey);

        Backend NETWORK = MineSkinClient::generate;
    }

    public interface Sleeper {

        void sleep(long millis) throws InterruptedException;
    }

    private static final class Job {

        final long id;
        final Request request;
        final Listener listener;
        volatile State state = State.QUEUED;

        Job(long id, Request request, Listener listener) {
            this.id = id;
            this.request = request;
            this.listener = listener;
        }
    }

    private final Backend backend;
    private final Supplier<String> apiKey;
    private final Executor main;
    private final SkinCache cache;
    private final Sleeper sleeper;
    private final AtomicLong ids = new AtomicLong();
    private final LinkedList<Job> queue = new LinkedList<>();
    private final Thread worker;
    private boolean closed;

    public SkinSigning(Backend backend, Supplier<String> apiKey, Executor main, SkinCache cache, Sleeper sleeper) {
        this.backend = backend;
        this.apiKey = apiKey;
        this.main = main;
        this.cache = cache;
        this.sleeper = sleeper;
        this.worker = new Thread(this::run, "numen-skin-signing");
        this.worker.setDaemon(true);
        this.worker.start();
    }

    public long submit(Request request, Listener listener) {
        SkinImage.check(request.png());
        Job job;
        int position;
        synchronized (this) {
            if (queue.size() >= MAX_PENDING) {
                return -1;
            }
            job = new Job(ids.incrementAndGet(), request, listener);
            queue.add(job);
            position = queue.size();
            notifyAll();
        }
        main.execute(() -> listener.queued(position));
        return job.id;
    }

    public synchronized List<Pending> pending() {
        List<Pending> out = new ArrayList<>();
        int position = 0;
        for (Job job : queue) {
            position++;
            out.add(new Pending(job.id, job.request.name(), job.state, position));
        }
        return out;
    }

    @Override
    public void close() {
        synchronized (this) {
            closed = true;
            notifyAll();
        }
        worker.interrupt();
    }

    private void run() {
        while (true) {
            Job job;
            synchronized (this) {
                while (queue.isEmpty() && !closed) {
                    try {
                        wait();
                    } catch (InterruptedException interrupted) {
                        return;
                    }
                }
                if (closed) {
                    return;
                }
                job = queue.getFirst();
                job.state = State.SIGNING;
            }
            Signed signed = null;
            SkinError problem = null;
            try {
                signed = sign(job);
            } catch (RuntimeException e) {
                problem = SkinError.fromError(e);
                Constants.LOG.warn("[numen-skin] signing {} failed: {}", job.request.name(), problem.getMessage());
            }
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            finish(job, signed, problem);
        }
    }

    private record Signed(SkinRef ref, SkinProfile skin, boolean fresh) {}

    private void finish(Job job, Signed signed, SkinError problem) {
        synchronized (this) {
            queue.remove(job);
        }
        main.execute(() -> {
            if (problem == null && signed.fresh()) {
                cache.put(signed.ref(), signed.skin());
            }
            job.listener.done(
                problem != null ? new Outcome(null, null, problem) : new Outcome(signed.ref(), signed.skin(), null));
        });
    }

    private Signed sign(Job job) {
        Request request = job.request;
        byte[] png = request.png();
        String variant = request.variant() != null ? request.variant() : SkinVariants.infer(png);
        SkinRef ref = SkinRef.of(png, variant);
        SkinProfile known = cache.find(ref);
        if (known != null) {
            return new Signed(ref, known, false);
        }
        int waited = 0;
        while (true) {
            try {
                MineSkinClient.Signed signed = backend.sign(png, variant, apiKey.get());
                return new Signed(ref, new SkinProfile(variant, signed.value(), signed.signature(), png), true);
            } catch (SkinError e) {
                int seconds = e.retryAfterSeconds() > 0 ? e.retryAfterSeconds() : DEFAULT_WAIT_SECONDS;
                if (!SkinError.RATE_LIMITED.equals(e.code()) || waited + seconds > MAX_WAIT_SECONDS) {
                    throw e;
                }
                waited += seconds;
                waitOut(job, seconds);
            }
        }
    }

    private void waitOut(Job job, int seconds) {
        job.state = State.WAITING;
        main.execute(() -> job.listener.waiting(seconds));
        try {
            sleeper.sleep(seconds * 1000L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw SkinError.of(interrupted, SkinError.INTERRUPTED);
        }
        job.state = State.SIGNING;
    }
}
