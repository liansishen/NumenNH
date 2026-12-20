package com.liansishen.numen.plugins.minecraft.pathing.util;

import java.util.Arrays;

/**
 * 极简原始 {@code long} 动态数组，替代 {@code it.unimi.dsi.fastutil.longs.LongArrayList}。
 */
public class LongArrayList {

    private long[] a;
    private int size;

    public LongArrayList() {
        this(8);
    }

    public LongArrayList(int capacity) {
        this.a = new long[Math.max(0, capacity)];
    }

    public boolean add(long k) {
        if (this.size == this.a.length) {
            this.a = Arrays.copyOf(this.a, Math.max(8, this.a.length * 2));
        }
        this.a[this.size++] = k;
        return true;
    }

    public long getLong(int index) {
        if (index < 0 || index >= this.size) {
            throw new IndexOutOfBoundsException("Index: " + index + ", Size: " + this.size);
        }
        return this.a[index];
    }

    public boolean contains(long k) {
        for (int i = 0; i < this.size; i++) {
            if (this.a[i] == k) {
                return true;
            }
        }
        return false;
    }

    public int size() {
        return this.size;
    }

    public boolean isEmpty() {
        return this.size == 0;
    }

    public void clear() {
        this.size = 0;
    }

    public long[] toLongArray() {
        return Arrays.copyOf(this.a, this.size);
    }
}
