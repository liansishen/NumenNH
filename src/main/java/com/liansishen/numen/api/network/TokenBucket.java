package com.liansishen.numen.api.network;

import java.util.function.LongSupplier;

public final class TokenBucket {

    private final long burst;
    private final long bytesPerSecond;
    private final LongSupplier nanos;
    private double tokens;
    private long lastNanos;

    public TokenBucket(long burst, long bytesPerSecond, LongSupplier nanos) {
        this.burst = burst;
        this.bytesPerSecond = bytesPerSecond;
        this.nanos = nanos;
        this.tokens = burst;
        this.lastNanos = nanos.getAsLong();
    }

    public synchronized boolean admit(int bytes) {
        refill();
        if (this.tokens < bytes) {
            return false;
        }
        this.tokens -= bytes;
        return true;
    }

    public synchronized long reserve(int bytes) {
        refill();
        this.tokens -= bytes;
        return this.tokens >= 0 ? 0 : (long) Math.ceil(-this.tokens / this.bytesPerSecond * 1e9);
    }

    public synchronized void refillFully() {
        this.tokens = this.burst;
        this.lastNanos = this.nanos.getAsLong();
    }

    private void refill() {
        long now = this.nanos.getAsLong();
        this.tokens = Math.min(this.burst, this.tokens + (now - this.lastNanos) / 1e9 * this.bytesPerSecond);
        this.lastNanos = now;
    }
}
