package com.liansishen.numen.api.agent.memory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntSupplier;

/**
 * 同伴自己写的札记：大脑持索引，正文经 {@link Shelf} 存服务端数据库。纯 JVM。
 */
public final class NoteBook {

    public static final int SOFT_MAX = 50;
    public static final List<String> TYPES = List.of("owner", "world", "lesson");
    public static final String DEFAULT_TYPE = "world";
    private static final String UNNAMED = "note-";

    public record Header(String name, String description, String type, int day) {}

    public record Note(String name, String description, String type, int day, String content) {

        public Header header() {
            return new Header(name, description, type, day);
        }
    }

    public interface Shelf {

        void put(Note note);

        void forget(String name);

        void clear();

        CompletableFuture<Note> get(String name);
    }

    private final Shelf shelf;
    private final Map<String, Header> headers = new HashMap<>();
    private int revision;
    private final IntSupplier today;

    public NoteBook(Shelf shelf, IntSupplier today) {
        this.shelf = shelf;
        this.today = today;
    }

    public synchronized void load(List<Header> served) {
        headers.clear();
        served.forEach(h -> headers.put(h.name(), h));
        revision++;
    }

    public synchronized void adopt(List<Header> taken) {
        taken.forEach(h -> headers.putIfAbsent(h.name(), h));
        revision++;
    }

    public synchronized List<Header> index() {
        List<Header> out = new ArrayList<>(headers.values());
        out.sort(Comparator.comparingInt(Header::day).reversed().thenComparing(Header::name));
        return out;
    }

    public synchronized Header find(String name) {
        String slug = slug(name);
        return slug.isEmpty() ? null : headers.get(slug);
    }

    public CompletableFuture<Note> read(String name) {
        Header found = find(name);
        return found == null ? CompletableFuture.completedFuture(null) : shelf.get(found.name());
    }

    public synchronized String formatXml() {
        List<Header> notes = index();
        if (notes.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("<memory count=\"").append(notes.size()).append('/').append(SOFT_MAX).append("\">\n");
        for (Header n : notes) {
            sb.append(n.name()).append(" | D").append(n.day()).append(' ').append(n.type())
                .append(" | ").append(n.description()).append('\n');
        }
        sb.append("</memory>");
        return sb.toString();
    }

    public synchronized int revision() {
        return revision;
    }

    public static String typeOrDefault(String type) {
        if (type == null) {
            return DEFAULT_TYPE;
        }
        if (!TYPES.contains(type)) {
            throw new IllegalArgumentException("type is one of " + String.join(", ", TYPES) + "; got \"" + type + "\"");
        }
        return type;
    }

    public synchronized Note write(String name, String description, String type, String content) {
        String slug = name == null ? freeName() : slug(name);
        if (slug.isEmpty()) {
            throw new IllegalArgumentException("name must contain letters or digits");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("description is required — it is the whole index line");
        }
        String line = description.strip().replaceAll("\\s*\\R\\s*", " ");
        Note note = new Note(slug, line, type, today.getAsInt(), content == null ? "" : content.strip());
        headers.put(slug, note.header());
        revision++;
        shelf.put(note);
        return note;
    }

    private String freeName() {
        int k = 1;
        while (headers.containsKey(UNNAMED + k)) {
            k++;
        }
        return UNNAMED + k;
    }

    public synchronized boolean forget(String name) {
        String slug = slug(name);
        if (slug.isEmpty() || headers.remove(slug) == null) {
            return false;
        }
        revision++;
        shelf.forget(slug);
        return true;
    }

    public synchronized void clear() {
        headers.clear();
        revision++;
        shelf.clear();
    }

    private static String slug(String name) {
        if (name == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (char c : name.strip().toLowerCase(Locale.ROOT).toCharArray()) {
            if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
                sb.append(c);
            } else if ((c == '-' || c == '_' || c == ' ') && sb.length() > 0
                && sb.charAt(sb.length() - 1) != '-') {
                    sb.append('-');
                }
        }
        while (sb.length() > 0 && sb.charAt(sb.length() - 1) == '-') {
            sb.setLength(sb.length() - 1);
        }
        return sb.length() > 64 ? sb.substring(0, 64) : sb.toString();
    }
}
