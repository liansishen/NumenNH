package com.liansishen.numen.api.compat.net;

import java.util.function.BiConsumer;
import java.util.function.Function;

import io.netty.buffer.ByteBuf;

/**
 * 轻量流编解码接口，替代 1.20.5+ {@code StreamCodec}。
 */
public interface StreamCodec<B extends ByteBuf, T> {

    void encode(B buf, T value);

    T decode(B buf);

    static <B extends ByteBuf, T> StreamCodec<B, T> of(BiConsumer<B, T> encoder, Function<B, T> decoder) {
        return new StreamCodec<>() {

            @Override
            public void encode(B buf, T value) {
                encoder.accept(buf, value);
            }

            @Override
            public T decode(B buf) {
                return decoder.apply(buf);
            }
        };
    }

    static <B extends ByteBuf, T> StreamCodec<B, T> unit(T value) {
        return of((buf, v) -> {}, buf -> value);
    }

    static <B extends ByteBuf, C, T1> StreamCodec<B, C> composite(StreamCodec<? super B, T1> c1,
        Function<C, T1> g1, Function<T1, C> ctor) {
        return of((buf, val) -> c1.encode(buf, g1.apply(val)), buf -> ctor.apply(c1.decode(buf)));
    }

    static <B extends ByteBuf, C, T1, T2> StreamCodec<B, C> composite(StreamCodec<? super B, T1> c1,
        Function<C, T1> g1, StreamCodec<? super B, T2> c2, Function<C, T2> g2, Function2<T1, T2, C> ctor) {
        return of((buf, val) -> {
            c1.encode(buf, g1.apply(val));
            c2.encode(buf, g2.apply(val));
        }, buf -> ctor.apply(c1.decode(buf), c2.decode(buf)));
    }

    static <B extends ByteBuf, C, T1, T2, T3> StreamCodec<B, C> composite(StreamCodec<? super B, T1> c1,
        Function<C, T1> g1, StreamCodec<? super B, T2> c2, Function<C, T2> g2, StreamCodec<? super B, T3> c3,
        Function<C, T3> g3, Function3<T1, T2, T3, C> ctor) {
        return of((buf, val) -> {
            c1.encode(buf, g1.apply(val));
            c2.encode(buf, g2.apply(val));
            c3.encode(buf, g3.apply(val));
        }, buf -> ctor.apply(c1.decode(buf), c2.decode(buf), c3.decode(buf)));
    }

    static <B extends ByteBuf, C, T1, T2, T3, T4> StreamCodec<B, C> composite(StreamCodec<? super B, T1> c1,
        Function<C, T1> g1, StreamCodec<? super B, T2> c2, Function<C, T2> g2, StreamCodec<? super B, T3> c3,
        Function<C, T3> g3, StreamCodec<? super B, T4> c4, Function<C, T4> g4, Function4<T1, T2, T3, T4, C> ctor) {
        return of((buf, val) -> {
            c1.encode(buf, g1.apply(val));
            c2.encode(buf, g2.apply(val));
            c3.encode(buf, g3.apply(val));
            c4.encode(buf, g4.apply(val));
        }, buf -> ctor.apply(c1.decode(buf), c2.decode(buf), c3.decode(buf), c4.decode(buf)));
    }

    static <B extends ByteBuf, C, T1, T2, T3, T4, T5> StreamCodec<B, C> composite(StreamCodec<? super B, T1> c1,
        Function<C, T1> g1, StreamCodec<? super B, T2> c2, Function<C, T2> g2, StreamCodec<? super B, T3> c3,
        Function<C, T3> g3, StreamCodec<? super B, T4> c4, Function<C, T4> g4, StreamCodec<? super B, T5> c5,
        Function<C, T5> g5, Function5<T1, T2, T3, T4, T5, C> ctor) {
        return of((buf, val) -> {
            c1.encode(buf, g1.apply(val));
            c2.encode(buf, g2.apply(val));
            c3.encode(buf, g3.apply(val));
            c4.encode(buf, g4.apply(val));
            c5.encode(buf, g5.apply(val));
        }, buf -> ctor.apply(c1.decode(buf), c2.decode(buf), c3.decode(buf), c4.decode(buf), c5.decode(buf)));
    }

    static <B extends ByteBuf, C, T1, T2, T3, T4, T5, T6> StreamCodec<B, C> composite(StreamCodec<? super B, T1> c1,
        Function<C, T1> g1, StreamCodec<? super B, T2> c2, Function<C, T2> g2, StreamCodec<? super B, T3> c3,
        Function<C, T3> g3, StreamCodec<? super B, T4> c4, Function<C, T4> g4, StreamCodec<? super B, T5> c5,
        Function<C, T5> g5, StreamCodec<? super B, T6> c6, Function<C, T6> g6,
        Function6<T1, T2, T3, T4, T5, T6, C> ctor) {
        return of((buf, val) -> {
            c1.encode(buf, g1.apply(val));
            c2.encode(buf, g2.apply(val));
            c3.encode(buf, g3.apply(val));
            c4.encode(buf, g4.apply(val));
            c5.encode(buf, g5.apply(val));
            c6.encode(buf, g6.apply(val));
        }, buf -> ctor.apply(
            c1.decode(buf),
            c2.decode(buf),
            c3.decode(buf),
            c4.decode(buf),
            c5.decode(buf),
            c6.decode(buf)));
    }

    @FunctionalInterface
    interface Function2<T1, T2, R> {
        R apply(T1 a, T2 b);
    }

    @FunctionalInterface
    interface Function3<T1, T2, T3, R> {
        R apply(T1 a, T2 b, T3 c);
    }

    @FunctionalInterface
    interface Function4<T1, T2, T3, T4, R> {
        R apply(T1 a, T2 b, T3 c, T4 d);
    }

    @FunctionalInterface
    interface Function5<T1, T2, T3, T4, T5, R> {
        R apply(T1 a, T2 b, T3 c, T4 d, T5 e);
    }

    @FunctionalInterface
    interface Function6<T1, T2, T3, T4, T5, T6, R> {
        R apply(T1 a, T2 b, T3 c, T4 d, T5 e, T6 f);
    }
}
