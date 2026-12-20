package com.liansishen.numen.api.network;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.network.payload.FragmentPayload;

public final class UplinkLane {

    private final TokenBucket bucket;
    private final Consumer<Payload> send;
    private final ExecutorService thread = Executors.newSingleThreadExecutor(task -> {
        Thread t = new Thread(task, "numen-uplink");
        t.setDaemon(true);
        return t;
    });
    private final AtomicLong epoch = new AtomicLong();

    public UplinkLane(TokenBucket bucket, Consumer<Payload> send) {
        this.bucket = bucket;
        this.send = send;
    }

    public void submit(List<Payload> packets) {
        long mine = this.epoch.get();
        this.thread.execute(() -> sendAll(packets, mine));
    }

    public void reset() {
        this.epoch.incrementAndGet();
        this.bucket.refillFully();
    }

    private void sendAll(List<Payload> packets, long mine) {
        try {
            for (Payload packet : packets) {
                if (this.epoch.get() != mine) {
                    return;
                }
                if (packet instanceof FragmentPayload fragment) {
                    long wait = this.bucket.reserve(fragment.chunk().length);
                    if (wait > 0) {
                        TimeUnit.NANOSECONDS.sleep(wait);
                    }
                    if (this.epoch.get() != mine) {
                        return;
                    }
                }
                this.send.accept(packet);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException failed) {
            Constants.LOG.error("[numen-net] a message could not be sent to the server and is dropped", failed);
        }
    }
}
