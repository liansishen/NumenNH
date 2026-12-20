package com.liansishen.numen.api;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

import com.liansishen.numen.api.agent.scope.Handle;
import com.liansishen.numen.api.sdk.Binder;

/**
 * 扩展问题抽象：出题方定义常量，回答者按名登记，提问时逐个隔离异常。
 */
public final class Question<T> {

    private final String id;
    private final Set<String> taken;
    private final Function<T, ? extends Collection<String>> fieldsOf;
    private final Map<String, T> answerers = new LinkedHashMap<>();
    private volatile long revision;

    private Question(String id, Set<String> taken, Function<T, ? extends Collection<String>> fieldsOf) {
        this.id = id;
        this.taken = Set.copyOf(taken);
        this.fieldsOf = fieldsOf;
    }

    public static <T> Question<T> of(String id) {
        return of(id, Set.of(), answerer -> Set.of());
    }

    public static <T> Question<T> of(String id, Set<String> taken, Function<T, ? extends Collection<String>> fieldsOf) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("a question needs an id");
        }
        return new Question<>(id, taken, Objects.requireNonNull(fieldsOf, "fieldsOf"));
    }

    public String id() {
        return this.id;
    }

    public Map<String, T> answerers() {
        synchronized (this.answerers) {
            return Collections.unmodifiableMap(new LinkedHashMap<>(this.answerers));
        }
    }

    public long revision() {
        return this.revision;
    }

    public Handle register(String name, T answerer) {
        Objects.requireNonNull(answerer, "answerer");
        String bad = Binder.badName(name);
        if (bad != null) {
            throw new IllegalArgumentException("question " + this.id + ": the name of an answerer: " + bad);
        }
        Collection<String> fields = this.fieldsOf.apply(answerer);
        for (String field : fields) {
            String wrong = Binder.badName(field);
            if (wrong != null) {
                throw new IllegalArgumentException(
                    "question " + this.id + ": the field '" + field + "' of answerer '" + name + "': " + wrong);
            }
            if (this.taken.contains(field)) {
                throw new IllegalArgumentException(
                    "question " + this.id + " keeps the name '" + field + "' for itself");
            }
        }
        synchronized (this.answerers) {
            if (this.answerers.containsKey(name)) {
                throw new IllegalArgumentException(
                    "question " + this.id + " already has an answerer named '" + name + "'");
            }
            for (String field : fields) {
                for (Map.Entry<String, T> other : this.answerers.entrySet()) {
                    if (this.fieldsOf.apply(other.getValue()).contains(field)) {
                        throw new IllegalArgumentException(
                            "question " + this.id + ": the field '" + field + "' is already answered by '"
                                + other.getKey() + "'");
                    }
                }
            }
            this.answerers.put(name, answerer);
            this.revision++;
        }
        return Handle.once(() -> {
            synchronized (this.answerers) {
                if (this.answerers.get(name) == answerer) {
                    this.answerers.remove(name);
                    this.revision++;
                }
            }
        });
    }

    public <R> void askAround(Function<T, R> ask, BiConsumer<String, R> merge) {
        askAround(this.id, answerers(), ask, merge);
    }

    public static <T, R> void askAround(String question, Map<String, T> answerers, Function<T, R> ask,
        BiConsumer<String, R> merge) {
        for (Map.Entry<String, T> answerer : answerers.entrySet()) {
            R said;
            try {
                said = ask.apply(answerer.getValue());
            } catch (RuntimeException e) {
                Constants.LOG.error(
                    "[numen] answerer '{}' of question {} failed; its answer is left out this time",
                    answerer.getKey(),
                    question,
                    e);
                continue;
            }
            if (said != null) {
                merge.accept(answerer.getKey(), said);
            }
        }
    }

    @Override
    public String toString() {
        return this.id;
    }
}
