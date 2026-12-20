package com.liansishen.numen.plugins.minecraft.pathing.util;

import java.util.Arrays;
import java.util.function.LongConsumer;

/**
 * 开放寻址原始 {@code long} 哈希集合，替代 {@code it.unimi.dsi.fastutil.longs.LongOpenHashSet}。
 */
public class LongOpenHashSet implements LongSet {

    private static final float LOAD_FACTOR = 0.75F;

    private long[] key;
    private int mask;
    private boolean containsNull;
    private int n;
    private int maxFill;
    private int size;

    public LongOpenHashSet() {
        this(16);
    }

    public LongOpenHashSet(int expected) {
        this.n = HashCommon.arraySize(Math.max(1, expected), LOAD_FACTOR);
        this.mask = this.n - 1;
        this.maxFill = HashCommon.maxFill(this.n, LOAD_FACTOR);
        this.key = new long[this.n + 1];
    }

    public LongOpenHashSet(LongSet copy) {
        this(Math.max(1, copy.size()));
        addAll(copy);
    }

    public LongOpenHashSet(long[] values) {
        this(values, 0, values.length);
    }

    public LongOpenHashSet(long[] values, int offset, int length) {
        this(Math.max(1, length));
        for (int i = 0; i < length; i++) {
            add(values[offset + i]);
        }
    }

    @Override
    public boolean contains(long k) {
        if (k == 0L) {
            return this.containsNull;
        }
        int pos = (int) HashCommon.mix(k) & this.mask;
        long curr = this.key[pos];
        if (curr == 0L) {
            return false;
        }
        if (curr == k) {
            return true;
        }
        while (true) {
            pos = (pos + 1) & this.mask;
            curr = this.key[pos];
            if (curr == 0L) {
                return false;
            }
            if (curr == k) {
                return true;
            }
        }
    }

    @Override
    public boolean add(long k) {
        if (k == 0L) {
            if (this.containsNull) {
                return false;
            }
            this.containsNull = true;
            this.size++;
            return true;
        }
        int pos = (int) HashCommon.mix(k) & this.mask;
        long curr = this.key[pos];
        while (curr != 0L) {
            if (curr == k) {
                return false;
            }
            pos = (pos + 1) & this.mask;
            curr = this.key[pos];
        }
        this.key[pos] = k;
        if (this.size++ >= this.maxFill) {
            rehash(this.n * 2);
        }
        return true;
    }

    @Override
    public boolean remove(long k) {
        if (k == 0L) {
            if (!this.containsNull) {
                return false;
            }
            this.containsNull = false;
            this.size--;
            return true;
        }
        int pos = (int) HashCommon.mix(k) & this.mask;
        long curr = this.key[pos];
        while (curr != 0L) {
            if (curr == k) {
                shiftKeys(pos);
                this.size--;
                return true;
            }
            pos = (pos + 1) & this.mask;
            curr = this.key[pos];
        }
        return false;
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
                    return;
                }
                int slot = (int) HashCommon.mix(curr) & this.mask;
                if (last <= pos ? (last >= slot || slot > pos) : (last >= slot && slot > pos)) {
                    break;
                }
                pos = (pos + 1) & this.mask;
            }
            this.key[last] = curr;
        }
    }

    private void rehash(int newN) {
        long[] oldKey = this.key;
        int newMask = newN - 1;
        long[] newKey = new long[newN + 1];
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
        }
        this.n = newN;
        this.mask = newMask;
        this.maxFill = HashCommon.maxFill(newN, LOAD_FACTOR);
        this.key = newKey;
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
        this.containsNull = false;
        Arrays.fill(this.key, 0L);
    }

    @Override
    public long[] toLongArray() {
        long[] out = new long[this.size];
        int idx = 0;
        if (this.containsNull) {
            out[idx++] = 0L;
        }
        for (int i = 0; i < this.n; i++) {
            if (this.key[i] != 0L) {
                out[idx++] = this.key[i];
            }
        }
        return out;
    }

    @Override
    public void forEach(LongConsumer action) {
        if (this.containsNull) {
            action.accept(0L);
        }
        for (int i = 0; i < this.n; i++) {
            long k = this.key[i];
            if (k != 0L) {
                action.accept(k);
            }
        }
    }
}
