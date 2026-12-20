package com.liansishen.numen.plugins.minecraft.init;

/**
 * 1.7.10 标签语法前缀常量（取代 1.21 {@code TagKey} 数据包注册）。
 */
public final class InitTag {

    public static final String TAG_PREFIX = "#";

    public static final String TAME_FOODS = "numen_minecraft:tame_foods";
    public static final String THROWAWAY = "numen_minecraft:throwaway";

    private InitTag() {}

    public static boolean isTagRef(String raw) {
        return raw != null && raw.startsWith(TAG_PREFIX);
    }

    public static String stripPrefix(String raw) {
        return isTagRef(raw) ? raw.substring(TAG_PREFIX.length()).trim() : raw;
    }
}
