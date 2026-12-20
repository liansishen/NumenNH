package com.liansishen.numen.plugins.minecraft.pathing.world;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.LongSupplier;

import com.liansishen.numen.api.compat.BlockState17;

/**
 * 按方块状态查的表：1.7.10 的 {@link BlockState17} 是按需构造的不可变值对象（非驻留单例），
 * 因此直接映射槽位使用 {@code state.hashCode()} 与 {@code entry.state.equals(state)}，完全兼容 EndlessIDs。
 */
final class StateTable<T> {

    private static final int SLOTS = 1 << 12;

    private record Entry<T>(BlockState17 state, T value) {}

    private static final class Contents<T> {
        final long revision;
        final ConcurrentHashMap<BlockState17, T> all = new ConcurrentHashMap<>();
        final Entry<?>[] slots = new Entry<?>[SLOTS];

        Contents(long revision) {
            this.revision = revision;
        }
    }

    private final Function<BlockState17, T> compute;
    private final LongSupplier revision;
    private final AtomicReference<Contents<T>> contents;

    StateTable(Function<BlockState17, T> compute) {
        this.compute = compute;
        this.revision = null;
        this.contents = new AtomicReference<>(new Contents<>(0));
    }

    StateTable(Function<BlockState17, T> compute, LongSupplier revision) {
        this.compute = compute;
        this.revision = revision;
        this.contents = new AtomicReference<>(new Contents<>(Long.MIN_VALUE));
    }

    @SuppressWarnings("unchecked")
    T of(BlockState17 state) {
        Contents<T> current = contents.get();
        if (revision != null) {
            long now = revision.getAsLong();
            if (current.revision != now) {
                current = renewed(current, now);
            }
        }
        int slot = state.hashCode() & (SLOTS - 1);
        Entry<?> entry = current.slots[slot];
        if (entry != null && entry.state.equals(state)) {
            return (T) entry.value;
        }
        T value = current.all.computeIfAbsent(state, compute);
        current.slots[slot] = new Entry<>(state, value);
        return value;
    }

    private Contents<T> renewed(Contents<T> stale, long now) {
        Contents<T> fresh = new Contents<>(now);
        return contents.compareAndSet(stale, fresh) ? fresh : contents.get();
    }
}
