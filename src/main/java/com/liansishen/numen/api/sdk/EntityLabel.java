package com.liansishen.numen.api.sdk;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.compat.McRegistries;

/**
 * 实体短身份：{@code kind@6位十六进制}（1.7.10 中将 {@code EntityList} 大驼峰名归一化为小写合法标识）。
 */
public final class EntityLabel {

    public static final int CODE_LENGTH = 6;
    private static final Pattern LABEL = Pattern.compile("([a-z0-9_./-]+)@([0-9a-f]{" + CODE_LENGTH + "})");
    private static final Pattern SHOWN_PLAYER = Pattern
        .compile("(player@([0-9a-f]{" + CODE_LENGTH + "}))(?: \\((.*)\\))?");
    private static final Pattern WRITTEN = Pattern.compile("\\b(" + LABEL.pattern() + ")(?: \\(([^)]*)\\))?");

    private EntityLabel() {}

    public static String code(UUID uuid) {
        return uuid.toString().substring(0, CODE_LENGTH).toLowerCase(Locale.ROOT);
    }

    public static String normalizeKind(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "entity";
        }
        int colon = raw.lastIndexOf(':');
        String path = colon >= 0 ? raw.substring(colon + 1) : raw;
        String lower = path.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_./-]", "_");
        return lower.isEmpty() ? "entity" : lower;
    }

    public static String of(Entity entity) {
        String kind = entity instanceof EntityPlayer ? "player" : normalizeKind(McRegistries.entityId(entity));
        return kind + "@" + code(entity.getUniqueID());
    }

    public static String name(Entity entity) {
        List<String> said = new ArrayList<>(1);
        Questions.ENTITY_NAME.askAround(answerer -> answerer.name(entity), (answerer, name) -> {
            if (name != null && !name.isBlank() && !said.contains(name)) {
                said.add(name);
            }
        });
        return String.join(" / ", said);
    }

    public static String shown(Entity entity) {
        return written(of(entity), name(entity));
    }

    public static String shown(UUID player, String name) {
        return written("player@" + code(player), name);
    }

    public static String written(String id, String name) {
        return name == null || name.isEmpty() ? id : id + " (" + name + ")";
    }

    public record ShownPlayer(String id, String code, String name) {}

    public static ShownPlayer readShown(String text) {
        Matcher m = text == null ? null : SHOWN_PLAYER.matcher(text);
        return m == null || !m.matches() ? null
            : new ShownPlayer(m.group(1), m.group(2), m.group(3) == null ? "" : m.group(3));
    }

    public static String named(String text, UnaryOperator<String> nameOf) {
        Matcher m = WRITTEN.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String name = nameOf.apply(m.group(1));
            m.appendReplacement(
                out,
                Matcher.quoteReplacement(name != null ? name : m.group(4) != null ? m.group(4) : m.group(2)));
        }
        return m.appendTail(out).toString();
    }

    public static boolean valid(String text) {
        return text != null && LABEL.matcher(text).matches();
    }

    public sealed interface Match<T> {

        record Found<T>(T entity) implements Match<T> {}

        record None<T>() implements Match<T> {}

        record Ambiguous<T>(List<T> candidates) implements Match<T> {}
    }

    static <T> Match<T> classify(List<T> hits) {
        return switch (hits.size()) {
            case 0 -> new Match.None<>();
            case 1 -> new Match.Found<>(hits.get(0));
            default -> new Match.Ambiguous<>(List.copyOf(hits));
        };
    }

    public static Match<Entity> find(WorldServer level, String label) {
        Matcher parsed = LABEL.matcher(label);
        if (!parsed.matches()) {
            throw new IllegalArgumentException("not an entity id: " + label);
        }
        String code = parsed.group(2);
        List<Entity> hits = new ArrayList<>();
        List<?> loaded = level.loadedEntityList;
        for (int i = 0; i < loaded.size(); i++) {
            Object obj = loaded.get(i);
            if (obj instanceof Entity e && !e.isDead && code(e.getUniqueID()).equals(code)) {
                hits.add(e);
            }
        }
        return classify(hits);
    }
}
