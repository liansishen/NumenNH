package com.liansishen.numen.api.agent.skill;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.prompt.NumenPrompts;
import com.liansishen.numen.api.library.EntryId;
import com.liansishen.numen.api.library.FrontMatter;
import com.liansishen.numen.api.library.Library;
import com.liansishen.numen.api.library.LibraryKind;

public final class SkillRegistry {

    public static final String SKILL_FILENAME = "SKILL.md";
    public static final LibraryKind KIND = LibraryKind.directories("skills", SKILL_FILENAME);

    private final Library library;
    private final Supplier<List<EntryId>> mounted;

    private long parsedAt = -1;
    private List<EntryId> parsedFor = List.of();
    private Map<String, SkillInfo> skills = Map.of();

    private SkillRegistry(Library library, Supplier<List<EntryId>> mounted) {
        this.library = library;
        this.mounted = mounted;
    }

    public static SkillRegistry of(Library library, Supplier<List<EntryId>> mounted) {
        return new SkillRegistry(library, mounted);
    }

    private synchronized Map<String, SkillInfo> skills() {
        long now = this.library.version();
        List<EntryId> hers = this.mounted.get();
        if (now != this.parsedAt || !hers.equals(this.parsedFor)) {
            Map<String, SkillInfo> next = new LinkedHashMap<>();
            Map<String, EntryId> from = new LinkedHashMap<>();
            for (Library.Entry entry : this.library.entries()) {
                if (!hers.contains(entry.id())) {
                    continue;
                }
                SkillInfo info = read(entry);
                if (info != null && (!next.containsKey(info.name())
                    || EntryId.MINE.equals(entry.id().namespace())
                        && !EntryId.MINE.equals(from.get(info.name()).namespace()))) {
                    next.put(info.name(), info);
                    from.put(info.name(), entry.id());
                }
            }
            this.skills = next;
            this.parsedAt = now;
            this.parsedFor = List.copyOf(hers);
        }
        return this.skills;
    }

    public Optional<SkillInfo> get(String name) {
        return Optional.ofNullable(skills().get(name));
    }

    public List<SkillInfo> available() {
        return skills().values().stream()
            .filter(info -> info.description() != null && !info.description().isBlank())
            .toList();
    }

    public String formatList() {
        List<SkillInfo> described = available();
        if (described.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(256);
        sb.append(NumenPrompts.SKILLS_INTRO).append("\n\n");
        for (SkillInfo s : described) {
            sb.append("- ").append(s.name()).append(": ").append(s.description().replaceAll("\\s+", " ").strip())
                .append('\n');
        }
        return sb.toString().stripTrailing();
    }

    public String readSupportFile(String skillName, String relPath) {
        SkillInfo skill = skills().get(skillName);
        if (skill == null) {
            throw new IllegalArgumentException("unknown skill: " + skillName);
        }
        return SkillFiles.read(skill.location().getParent(), skillName, relPath);
    }

    public static SkillInfo read(Library.Entry entry) {
        Path file = entry.path().resolve(SKILL_FILENAME).toAbsolutePath();
        SkillInfo info = parse(entry.text(), file);
        if (info == null) {
            Constants.LOG.warn("[numen-skill] {} missing required 'name:' frontmatter; skipping", file);
        }
        return info;
    }

    private static SkillInfo parse(String raw, Path location) {
        FrontMatter.Parsed parsed = FrontMatter.parse(raw);
        String name = parsed.frontmatter().get("name");
        if (name == null || name.isBlank()) {
            return null;
        }
        String description = parsed.frontmatter().get("description");
        if (description != null && description.isBlank()) {
            description = null;
        }
        return new SkillInfo(name.trim(), description, parsed.content(), location);
    }
}
