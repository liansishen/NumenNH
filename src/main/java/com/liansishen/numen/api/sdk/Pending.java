package com.liansishen.numen.api.sdk;

import java.util.function.Consumer;
import java.util.function.Function;

import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

public final class Pending<R> {

    private Consumer<R> onValue;
    private Consumer<ApiError> onError;
    private boolean done;
    private R value;
    private ApiError error;
    private String stderr = "";

    private Pending() {}

    public static <R> Pending<R> create() {
        return new Pending<>();
    }

    public static <R> Pending<R> of(R value) {
        Pending<R> p = new Pending<>();
        p.complete(value);
        return p;
    }

    public static <R> Pending<R> failed(ApiError error) {
        Pending<R> p = new Pending<>();
        p.fail(error);
        return p;
    }

    public synchronized void complete(R value) {
        settle(value, null);
    }

    public synchronized void fail(ApiError error) {
        settle(null, error);
    }

    private void settle(R value, ApiError error) {
        if (this.done) {
            throw new IllegalStateException(
                "a Pending has one outcome; it already has "
                    + (this.error != null ? "failed: " + this.error.getMessage() : "a value"));
        }
        this.done = true;
        this.value = value;
        this.error = error;
        if (this.onValue != null) {
            deliver();
        }
    }

    public <S> Pending<S> then(Function<R, S> next) {
        Pending<S> out = new Pending<>();
        whenDone(v -> {
            S s;
            try {
                s = next.apply(v);
            } catch (ApiError failed) {
                out.fail(failed);
                return;
            }
            out.stderr = this.stderr;
            out.complete(s);
        }, out::fail);
        return out;
    }

    public <S> Pending<S> thenWait(Function<R, Pending<S>> next) {
        Pending<S> out = new Pending<>();
        whenDone(v -> {
            Pending<S> then;
            try {
                then = next.apply(v);
            } catch (ApiError failed) {
                out.fail(failed);
                return;
            }
            then.whenDone(s -> {
                out.stderr = joined(this.stderr, then.stderr);
                out.complete(s);
            }, out::fail);
        }, out::fail);
        return out;
    }

    public synchronized void report(String words) {
        this.stderr = words == null ? "" : words.strip();
    }

    synchronized String stderr() {
        return this.stderr;
    }

    private static String joined(String a, String b) {
        return a.isEmpty() ? b : b.isEmpty() ? a : a + " " + b;
    }

    synchronized void whenDone(Consumer<R> onValue, Consumer<ApiError> onError) {
        if (this.onValue != null) {
            throw new IllegalStateException("a Pending is waited for once");
        }
        this.onValue = onValue;
        this.onError = onError;
        if (this.done) {
            deliver();
        }
    }

    private void deliver() {
        if (this.error != null) {
            this.onError.accept(this.error);
        } else {
            this.onValue.accept(this.value);
        }
    }

    synchronized void interrupt(String why) {
        if (!this.done) {
            settle(null, new ApiError(ErrorKind.INTERRUPTED, why, null));
        }
    }
}
