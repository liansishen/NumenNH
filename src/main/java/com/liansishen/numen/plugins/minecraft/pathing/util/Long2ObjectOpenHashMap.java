package com.liansishen.numen.plugins.minecraft.pathing.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.function.LongFunction;

/**
 * 开放寻址 {@code long -> V} 哈希表，替代 {@code it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap}。
 */
public class Long2ObjectOpenHashMap<V> {

    private static final float LOAD_FACTOR = 0.75F;

    @FunctionalInterface
    public interface LongObjConsumer<V> {

        void accept(long key, V value);
    }

    private long[] key;
    private Object[] value;
    private int mask;
    private boolean containsNullKey;
    private Object nullValue;
    private int n;
    private int maxFill;
    private int size;

    public Long2ObjectOpenHashMap() {
        this(16);
    }

    public Long2ObjectOpenHashMap(int expected) {
        this.n = HashCommon.arraySize(Math.max(1, expected), LOAD_FACTOR);
        this.mask = this.n - 1;
        this.maxFill = HashCommon.maxFill(this.n, LOAD_FACTOR);
        this.key = new long[this.n + 1];
        this.value = new Object[this.n + 1];
    }

    @SuppressWarnings("unchecked")
    public V get(long k) {
        if (k == 0L) {
            return this.containsNullKey ? (V) this.nullValue : null;
        }
        int pos = (int) HashCommon.mix(k) & this.mask;
        long curr = this.key[pos];
        while (curr != 0L) {
            if (curr == k) {
                return (V) this.value[pos];
            }
            pos = (pos + 1) & this.mask;
            curr = this.key[pos];
        }
        return null;
    }

    public boolean containsKey(long k) {
        if (k == 0L) {
            return this.containsNullKey;
        }
        int pos = (int) HashCommon.mix(k) & this.mask;
        long curr = this.key[pos];
        while (curr != 0L) {
            if (curr == k) {
                return true;
            }
            pos = (pos + 1) & this.mask;
            curr = this.key[pos];
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    public V put(long k, V v) {
        if (k == 0L) {
            V old = this.containsNullKey ? (V) this.nullValue : null;
            this.nullValue = v;
            if (!this.containsNullKey) {
                this.containsNullKey = true;
                this.size++;
            }
            return old;
        }
        int pos = (int) HashCommon.mix(k) & this.mask;
        long curr = this.key[pos];
        while (curr != 0L) {
            if (curr == k) {
                V old = (V) this.value[pos];
                this.value[pos] = v;
                return old;
            }
            pos = (pos + 1) & this.mask;
            curr = this.key[pos];
        }
        this.key[pos] = k;
        this.value[pos] = v;
        if (this.size++ >= this.maxFill) {
            rehash(this.n * 2);
        }
        return null;
    }

    public V computeIfAbsent(long k, LongFunction<? extends V> mappingFunction) {
        if (containsKey(k)) {
            V existing = get(k);
            if (existing != null) {
                return existing;
            }
        }
        V created = mappingFunction.apply(k);
        if (created != null) {
            put(k, created);
        }
        return created;
    }

    @SuppressWarnings("unchecked")
    public V remove(long k) {
        if (k == 0L) {
            if (!this.containsNullKey) {
                return null;
            }
            V old = (V) this.nullValue;
            this.containsNullKey = false;
            this.nullValue = null;
            this.size--;
            return old;
        }
        int pos = (int) HashCommon.mix(k) & this.mask;
        long curr = this.key[pos];
        while (curr != 0L) {
            if (curr == k) {
                V old = (V) this.value[pos];
                shiftKeys(pos);
                this.size--;
                return old;
            }
            pos = (pos + 1) & this.mask;
            curr = this.key[pos];
        }
        return null;
    }

    private void shiftKeys(int pos) {
        int last;
        long curr;
        while (true) {
            last = pos;
            pos = (pos + 1) & this.mask;
            while (true) {
                curr = this.key[pos];
                if (curr == 0L) {
                    this.key[last] = 0L;
                    this.value[last] = null;
                    return;
                }
                int slot = (int) HashCommon.mix(curr) & this.mask;
                if (last <= pos ? (last >= slot || slot > pos) : (last >= slot && slot > pos)) {
                    break;
                }
                pos = (pos + 1) & this.mask;
            }
            this.key[last] = curr;
            this.value[last] = this.value[pos];
        }
    }

    private void rehash(int newN) {
        long[] oldKey = this.key;
        Object[] oldVal = this.value;
        int newMask = newN - 1;
        long[] newKey = new long[newN + 1];
        Object[] newVal = new Object[newN + 1];
        for (int i = 0; i < this.n; i++) {
            long k = oldKey[i];
            if (k == 0L) {
                continue;
            }
            int pos = (int) HashCommon.mix(k) & newMask;
            while (newKey[pos] != 0L) {
                pos = (pos + 1) & newMask;
            }
            newKey[pos] = k;
            newVal[pos] = oldVal[i];
        }
        this.n = newN;
        this.mask = newMask;
        this.maxFill = HashCommon.maxFill(newN, LOAD_FACTOR);
        this.key = newKey;
        this.value = newVal;
    }

    public int size() {
        return this.size;
    }

    public boolean isEmpty() {
        return this.size == 0;
    }

    public void clear() {
        if (this.size == 0) {
            return;
        }
        this.size = 0;
        this.containsNullKey = false;
        this.nullValue = null;
        Arrays.fill(this.key, 0L);
        Arrays.fill(this.value, null);
    }

    @SuppressWarnings("unchecked")
    public Collection<V> values() {
        List<V> out = new ArrayList<>(this.size);
        if (this.containsNullKey) {
            out.add((V) this.nullValue);
        }
        for (int i = 0; i < this.n; i++) {
            if (this.key[i] != 0L) {
                out.add((V) this.value[i]);
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public void forEach(LongObjConsumer<? super V> action) {
        if (this.containsNullKey) {
            action.accept(0L, (V) this.nullValue);
        }
        for (int i = 0; i < this.n; i++) {
            long k = this.key[i];
            if (k != 0L) {
                action.accept(k, (V) this.value[i]);
            }
        }
    }

    @SuppressWarnings("unchecked")
    public void long2ObjectEntrySetForEach(LongObjConsumer<? super V> action) {
        forEach(action);
    }
}
