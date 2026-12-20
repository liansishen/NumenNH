package com.liansishen.numen.api.client.skin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import com.liansishen.numen.api.Constants;

/**
 * 在系统文件管理器里打开文件夹（1.7.10，不依赖 AWT Desktop 也不依赖 1.21 Util）。
 */
public final class FolderOpener {

    private FolderOpener() {}

    public static boolean available() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win") || os.contains("mac")) {
            return true;
        }
        return onPath("xdg-open");
    }

    public static void open(Path dir) {
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            Constants.LOG.warn("[numen-skin] cannot create the skin folder {}: {}", dir, e.toString());
            return;
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String target = dir.toAbsolutePath().toString();
        try {
            if (os.contains("win")) {
                new ProcessBuilder("explorer.exe", target).start();
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", target).start();
            } else if (onPath("xdg-open")) {
                new ProcessBuilder("xdg-open", target).start();
            }
        } catch (IOException e) {
            Constants.LOG.warn("[numen-skin] cannot open folder {}: {}", dir, e.toString());
        }
    }

    private static boolean onPath(String program) {
        String path = System.getenv("PATH");
        if (path == null) {
            return false;
        }
        for (String entry : path.split(File.pathSeparator)) {
            if (!entry.isEmpty() && Files.isExecutable(Path.of(entry, program))) {
                return true;
            }
        }
        return false;
    }
}
