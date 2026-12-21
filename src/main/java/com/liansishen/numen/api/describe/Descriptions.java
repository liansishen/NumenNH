package com.liansishen.numen.api.describe;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import com.liansishen.numen.api.Question;
import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 问一圈“这是什么”并合并各回答者声明的字段。
 */
public final class Descriptions {

    private Descriptions() {}

    public static <T> Map<String, Object> of(Question<Describer<T>> question, NumenPlayer her, T target) {
        return ask(question, her, target, describer -> true);
    }

    public static <T> Map<String, Object> everyTurn(Question<Describer<T>> question, NumenPlayer her, T target) {
        return ask(question, her, target, Describer::isEveryTurn);
    }

    private static <T> Map<String, Object> ask(Question<Describer<T>> question, NumenPlayer her, T target,
        Predicate<Describer<T>> asked) {
        Map<String, Object> out = new LinkedHashMap<>();
        question.askAround(
            describer -> asked.test(describer) ? describer.describe(her, target) : null,
            (name, said) -> out.putAll(said));
        return Collections.unmodifiableMap(out);
    }

    public static List<Describer.Field> declared(Question<? extends Describer<?>> question) {
        return declaredForNamespace(question, null);
    }

    public static List<Describer.Field> declaredForNamespace(Question<? extends Describer<?>> question, String namespace) {
        List<Describer.Field> out = new ArrayList<>();
        question.answerers().values().forEach(describer -> {
            for (Describer.Field field : describer.fields()) {
                if (namespace == null || field.namespace() == null || field.namespace().equals(namespace)) {
                    out.add(field);
                }
            }
        });
        return out;
    }
}
