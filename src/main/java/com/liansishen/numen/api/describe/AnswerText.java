package com.liansishen.numen.api.describe;

import java.util.Map;

import com.liansishen.numen.script.ScriptEngine;

/**
 * 问一圈得到的回答写成一行短话：{@code id{"字段":值,...}}，没人说话就只有 id。
 */
public final class AnswerText {

    private AnswerText() {}

    public static String of(String id, Map<String, Object> fields) {
        return fields.isEmpty() ? id : id + ScriptEngine.IN_USE.display(fields);
    }
}
