package com.liansishen.numen.plugins.minecraft.pathing.util;

import java.util.Collections;
import java.util.Set;

/**
 * {@link Long2DoubleMap} 常用工厂与空实例，替代 {@code it.unimi.dsi.fastutil.longs.Long2DoubleMaps}。
 */
public final class Long2DoubleMaps {

    public static final Long2DoubleMap EMPTY_MAP = new Long2DoubleMap() {
        @Override
        public double get(long k) {
            return 0.0D;
        }

        @Override
        public double put(long k, double v) {
            throw new UnsupportedOperationException();
        }

        @Override
        public double remove(long k) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean containsKey(long k) {
            return false;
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
        public Set<Entry> long2DoubleEntrySet() {
            return Collections.emptySet();
        }

        @Override
        public LongSet keySet() {
            return LongSets.EMPTY_SET;
        }
    };

    private Long2DoubleMaps() {}

    public static Long2DoubleMap unmodifiable(Long2DoubleMap delegate) {
        if (delegate == null || delegate.isEmpty()) {
            return EMPTY_MAP;
        }
        return new Long2DoubleMap() {
            @Override
            public double get(long k) {
                return delegate.get(k);
            }

            @Override
            public double getOrDefault(long k, double defaultValue) {
                return delegate.getOrDefault(k, defaultValue);
            }

            @Override
            public double put(long k, double v) {
                throw new UnsupportedOperationException();
            }

            @Override
            public double remove(long k) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean containsKey(long k) {
                return delegate.containsKey(k);
            }

            @Override
            public double defaultReturnValue() {
                return delegate.defaultReturnValue();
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
            public Set<Entry> long2DoubleEntrySet() {
                return Collections.unmodifiableSet(delegate.long2DoubleEntrySet());
            }
        };
    }
}
