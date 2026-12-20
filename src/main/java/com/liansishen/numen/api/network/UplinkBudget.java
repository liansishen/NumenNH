package com.liansishen.numen.api.network;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

public final class UplinkBudget {

    private final long burst;
    private final long bytesPerSecond;
    private final LongSupplier nanos;
    private final Map<UUID, TokenBucket> buckets = new ConcurrentHashMap<>();

    public UplinkBudget(long burst, long bytesPerSecond, LongSupplier nanos) {
        this.burst = burst;
        this.bytesPerSecond = bytesPerSecond;
        this.nanos = nanos;
    }

    public boolean admit(UUID player, int bytes) {
        return this.buckets.computeIfAbsent(player, id -> new TokenBucket(this.burst, this.bytesPerSecond, this.nanos))
            .admit(bytes);
    }

    public void forget(UUID player) {
        this.buckets.remove(player);
    }
}
