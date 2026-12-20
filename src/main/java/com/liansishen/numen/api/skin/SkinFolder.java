package com.liansishen.numen.api.skin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.NumenPaths;

public final class SkinFolder {

    public record Entry(String name, long size, long modified) {}

    private static final String SUFFIX = ".png";

    private final Path dir;

    public SkinFolder(Path dir) {
        this.dir = dir;
    }

    public static SkinFolder here() {
        return new SkinFolder(NumenPaths.skins());
    }

    public Path dir() {
        return dir;
    }

    public List<Entry> list() {
        List<Entry> out = new ArrayList<>();
        files().forEach((name, file) -> {
            try {
                out.add(new Entry(name, Files.size(file), Files.getLastModifiedTime(file).toMillis()));
            } catch (IOException vanished) {
                // 列的这一刻被删了：就当它不在
            }
        });
        return out;
    }

    public byte[] read(String name) {
        Path file = files().get(name);
        if (file == null) {
            throw SkinError.of(SkinError.BAD_IMAGE, "there is no skin \"" + name + "\" in the skins folder");
        }
        byte[] png;
        try {
            png = Files.readAllBytes(file);
        } catch (IOException e) {
            throw SkinError.of(e, SkinError.BAD_IMAGE, "the file cannot be read");
        }
        SkinImage.check(png);
        return png;
    }

    private Map<String, Path> files() {
        Map<String, Path> out = new TreeMap<>();
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (Stream<Path> children = Files.list(dir)) {
            for (Path file : children.filter(Files::isRegularFile).toList()) {
                String leaf = file.getFileName().toString();
                if (leaf.toLowerCase(Locale.ROOT).endsWith(SUFFIX)) {
                    out.put(leaf.substring(0, leaf.length() - SUFFIX.length()), file);
                }
            }
        } catch (IOException e) {
            Constants.LOG.warn("[numen-skin] cannot read the skin folder {}: {}", dir, e.toString());
        }
        return out;
    }
}
