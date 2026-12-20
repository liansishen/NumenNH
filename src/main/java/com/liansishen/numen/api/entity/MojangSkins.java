package com.liansishen.numen.api.entity;

/**
 * Mojang 签名的皮肤数据结构与合法玩家名校验。
 */
public final class MojangSkins {

    public record Skin(String value, String signature) {}

    private MojangSkins() {}

    public static boolean validName(String s) {
        return s != null && s.matches("[A-Za-z0-9_]{3,16}");
    }
}
