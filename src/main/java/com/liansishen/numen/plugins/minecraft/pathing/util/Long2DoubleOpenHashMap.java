package com.liansishen.numen.plugins.minecraft.pathing.util;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 开放寻址 {@code long -> double} 哈希表，替代 {@code it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap}。
 */
public class Long2DoubleOpenHashMap implements Long2DoubleMap {

    private static final float LOAD_FACTOR = 0.75F;

    private long[] key;
    private double[] value;
    private int mask;
    private boolean containsNullKey;
    private double nullValue;
    private int n;
    private int maxFill;
    private int size;
    private double defRetValue;

    public Long2DoubleOpenHashMap() {
        this(16);
    }

    public Long2DoubleOpenHashMap(int expected) {
        this.n = HashCommon.arraySize(Math.max(1, expected), LOAD_FACTOR);
        this.mask = this.n - 1;
        this.maxFill = HashCommon.maxFill(this.n, LOAD_FACTOR);
        this.key = new long[this.n + 1];
        this.value = new double[this.n + 1];
    }

    public Long2DoubleOpenHashMap(Long2DoubleMap copy) {
        this(Math.max(1, copy.size()));
        this.defRetValue = copy.defaultReturnValue();
        for (Entry e : copy.long2DoubleEntrySet()) {
            put(e.getLongKey(), e.getDoubleValue());
        }
    }

    @Override
    public double defaultReturnValue() {
        return this.defRetValue;
    }

    @Override
    public void defaultReturnValue(double rv) {
        this.defRetValue = rv;
    }

    @Override
    public double get(long k) {
        if (k == 0L) {
            return this.containsNullKey ? this.nullValue : this.defRetValue;
        }
        int pos = (int) HashCommon.mix(k) & this.mask;
        long curr = this.key[pos];
        while (curr != 0L) {
            if (curr == k) {
                return this.value[pos];
            }
            pos = (pos + 1) & this.mask;
            curr = this.key[pos];
        }
        return this.defRetValue;
    }

    @Override
    public double getOrDefault(long k, double defaultValue) {
        if (k == 0L) {
            return this.containsNullKey ? this.nullValue : defaultValue;
        }
        int pos = (int) HashCommon.mix(k) & this.mask;
        long curr = this.key[pos];
        while (curr != 0L) {
            if (curr == k) {
                return this.value[pos];
            }
            pos = (pos + 1) & this.mask;
            curr = this.key[pos];
        }
        return defaultValue;
    }

    @Override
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

    @Override
    public double put(long k, double v) {
        if (k == 0L) {
            double old = this.containsNullKey ? this.nullValue : this.defRetValue;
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
                double old = this.value[pos];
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
        return this.defRetValue;
    }

    public double addTo(long k, double incr) {
        double old = containsKey(k) ? get(k) : this.defRetValue;
        put(k, old + incr);
        return old;
    }

    public double mergeDouble(long k, double v, java.util.function.DoubleBinaryOperator remapping) {
        double next = containsKey(k) ? remapping.applyAsDouble(get(k), v) : v;
        put(k, next);
        return next;
    }

    @Override
    public double remove(long k) {
        if (k == 0L) {
            if (!this.containsNullKey) {
                return this.defRetValue;
            }
            double old = this.nullValue;
            this.containsNullKey = false;
            this.nullValue = 0.0D;
            this.size--;
            return old;
        }
        int pos = (int) HashCommon.mix(k) & this.mask;
        long curr = this.key[pos];
        while (curr != 0L) {
            if (curr == k) {
                double old = this.value[pos];
                shiftKeys(pos);
                this.size--;
                return old;
            }
            pos = (pos + 1) & this.mask;
            curr = this.key[pos];
        }
        return this.defRetValue;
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
                    this.value[last] = 0.0D;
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
        double[] oldVal = this.value;
        int newMask = newN - 1;
        long[] newKey = new long[newN + 1];
        double[] newVal = new double[newN + 1];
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

    @Override
    public int size() {
        return this.size;
    }

    @Override
    public boolean isEmpty() {
        return this.size == 0;
    }

    @Override
    public void clear() {
        if (this.size == 0) {
            return;
        }
        this.size = 0;
        this.containsNullKey = false;
        this.nullValue = 0.0D;
        Arrays.fill(this.key, 0L);
    }

    @Override
    public Set<Entry> long2DoubleEntrySet() {
        Set<Entry> out = new HashSet<>(Math.max(4, this.size));
        if (this.containsNullKey) {
            out.add(new SimpleEntry(0L, this.nullValue));
        }
        for (int i = 0; i < this.n; i++) {
            long k = this.key[i];
            if (k != 0L) {
                out.add(new SimpleEntry(k, this.value[i]));
            }
        }
        return out;
    }

    private record SimpleEntry(long key, double value) implements Entry {

        @Override
        public long getLongKey() {
            return this.key;
        }

        @Override
        public double getDoubleValue() {
            return this.value;
        }
    }
}
