package com.liansishen.numen.plugins.minecraft.pathing.util;

import java.util.function.LongConsumer;

/**
 * {@link LongSet} 常用工厂与空实例，替代 {@code it.unimi.dsi.fastutil.longs.LongSets}。
 */
public final class LongSets {

    public static final LongSet EMPTY_SET = new LongSet() {
        @Override
        public boolean contains(long k) {
            return false;
        }

        @Override
        public boolean add(long k) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean remove(long k) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int size() {
            return 0;
        }

        @Override
        public boolean isEmpty() {
            return true;
        }

        @Override
        public void clear() {
            throw new UnsupportedOperationException();
        }

        @Override
        public long[] toLongArray() {
            return new long[0];
        }

        @Override
        public void forEach(LongConsumer action) {}
    };

    private LongSets() {}

    public static LongSet singleton(long element) {
        return new LongSet() {
            @Override
            public boolean contains(long k) {
                return k == element;
            }

            @Override
            public boolean add(long k) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean remove(long k) {
                throw new UnsupportedOperationException();
            }

            @Override
            public int size() {
                return 1;
            }

            @Override
            public boolean isEmpty() {
                return false;
            }

            @Override
            public void clear() {
                throw new UnsupportedOperationException();
            }

            @Override
            public long[] toLongArray() {
                return new long[] { element };
            }

            @Override
            public void forEach(LongConsumer action) {
                action.accept(element);
            }
        };
    }

    public static LongSet unmodifiable(LongSet delegate) {
        if (delegate == null || delegate.isEmpty()) {
            return EMPTY_SET;
        }
        return new LongSet() {
            @Override
            public boolean contains(long k) {
                return delegate.contains(k);
            }

            @Override
            public boolean add(long k) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean remove(long k) {
                throw new UnsupportedOperationException();
            }

            @Override
            public int size() {
                return delegate.size();
            }

            @Override
            public boolean isEmpty() {
                return delegate.isEmpty();
            }

            @Override
            public void clear() {
                throw new UnsupportedOperationException();
            }

            @Override
            public long[] toLongArray() {
                return delegate.toLongArray();
            }

            @Override
            public void forEach(LongConsumer action) {
                delegate.forEach(action);
            }
        };
    }
}
