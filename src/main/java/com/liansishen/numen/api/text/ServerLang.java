package com.liansishen.numen.api.text;

import java.lang.reflect.Field;
import java.util.Locale;

import net.minecraft.entity.player.EntityPlayerMP;

/**
 * 服务端读取玩家客户端语言（1.7.10 通过反射读取 {@code EntityPlayerMP.translator}，SRG {@code field_71148_cg}）。
 */
public final class ServerLang {

    private static final Field TRANSLATOR_FIELD = resolveTranslatorField();

    private ServerLang() {}

    private static Field resolveTranslatorField() {
        for (String name : new String[] { "translator", "field_71148_cg" }) {
            try {
                Field field = EntityPlayerMP.class.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {}
        }
        return null;
    }

    public static String localeOf(EntityPlayerMP player) {
        if (player == null || TRANSLATOR_FIELD == null) {
            return "en_us";
        }
        try {
            Object raw = TRANSLATOR_FIELD.get(player);
            if (raw instanceof String s && !s.isBlank()) {
                return s.toLowerCase(Locale.ROOT);
            }
        } catch (IllegalAccessException | RuntimeException ignored) {}
        return "en_us";
    }

    public static String languageName(String locale) {
        if (locale == null || locale.isBlank()) {
            return "English (United States)";
        }
        String name = Locale.forLanguageTag(locale.replace('_', '-')).getDisplayName(Locale.ENGLISH);
        return name.isBlank() ? locale : name;
    }
}
