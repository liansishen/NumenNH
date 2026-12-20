package com.liansishen.numen.api.agent.memory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.library.FrontMatter;

/**
 * 把客户端旧 {@code memory/} 目录下的带 front matter 札记一次性交给服务端后改名保留。
 */
public final class LegacyNotes {

    public static final String DIRECTORY = "memory";
    private static final String HANDED_OVER = "memory.handed-over";

    private LegacyNotes() {}

    public static List<NoteBook.Note> read(Path dir) {
        List<NoteBook.Note> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (Stream<Path> list = Files.list(dir)) {
            for (Path file : list.sorted().toList()) {
                if (file.getFileName().toString().endsWith(".md")) {
                    NoteBook.Note note = parse(file);
                    if (note != null) {
                        out.add(note);
                    }
                }
            }
        } catch (IOException e) {
            Constants.LOG.warn("[numen-memory] cannot read the old notes directory {}: {}", dir, e.toString());
        }
        return out;
    }

    public static void handedOver(Path dir) {
        try {
            Files.move(dir, dir.resolveSibling(HANDED_OVER), StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Constants.LOG.warn(
                "[numen-memory] the server answered for the notes in {}, but the directory could not be renamed: {}",
                dir,
                e.toString());
        }
    }

    private static NoteBook.Note parse(Path file) {
        String stem = file.getFileName().toString();
        stem = stem.substring(0, stem.length() - ".md".length());
        try {
            FrontMatter.Parsed parsed = FrontMatter.parse(Files.readString(file, StandardCharsets.UTF_8));
            String description = parsed.frontmatter().get("description");
            if (description == null || description.isBlank()) {
                Constants.LOG.warn("[numen-memory] {} has no description, left out", file);
                return null;
            }
            int day = 0;
            try {
                day = Integer.parseInt(parsed.frontmatter().getOrDefault("day", "0").trim());
            } catch (NumberFormatException notANumber) {
                // 手改过的文件：天数读不出就当第 0 天
            }
            return new NoteBook.Note(
                stem,
                description.strip(),
                parsed.frontmatter().getOrDefault("type", NoteBook.DEFAULT_TYPE),
                day,
                parsed.content().strip());
        } catch (IOException e) {
            Constants.LOG.warn("[numen-memory] cannot read {}: {}", file, e.toString());
            return null;
        }
    }
}
