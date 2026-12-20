package com.liansishen.numen.api.agent.skill;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.liansishen.numen.api.Constants;

public final class SkillFiles {

    public static final long MAX_BYTES = 256 * 1024;

    private SkillFiles() {}

    public static String read(Path dir, String skill, String relPath) {
        if (relPath == null || relPath.isBlank()) {
            throw new IllegalArgumentException("file is required");
        }
        Path target = dir.resolve(relPath).normalize();
        if (!target.startsWith(dir.normalize())) {
            throw new IllegalArgumentException("file must stay inside the skill directory");
        }
        try {
            if (!Files.isRegularFile(target)) {
                throw new IllegalArgumentException(
                    "no such file in skill " + skill + ": " + relPath + "; available: " + String.join(", ", list(dir)));
            }
            if (Files.size(target) > MAX_BYTES) {
                throw new IllegalArgumentException(
                    relPath + " exceeds the " + (MAX_BYTES / 1024) + "KB support-file cap");
            }
            return Files.readString(target, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("cannot read " + relPath + ": " + e.getMessage(), e);
        }
    }

    public static List<String> list(Path dir) {
        List<String> out = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(dir)) {
            stream.filter(Files::isRegularFile)
                .filter(f -> !f.getFileName().toString().equals(SkillRegistry.SKILL_FILENAME))
                .forEach(f -> out.add(dir.relativize(f).toString().replace(File.separatorChar, '/')));
        } catch (IOException e) {
            Constants.LOG.warn("[numen-skill] cannot list support files in {}", dir, e);
        }
        out.sort(String::compareTo);
        return out;
    }
}
