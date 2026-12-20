package com.liansishen.numen.api.platform.forge;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.FileSystem;
import java.nio.file.FileSystemAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.launchwrapper.Launch;

import com.liansishen.numen.api.platform.services.IPlatformHelper;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModContainer;

/**
 * Forge 1.7.10 (GTNH 2.9) 平台助手实现；在无 FML 单测环境下优雅降级。
 */
public final class ForgePlatformHelper implements IPlatformHelper {

    private static volatile Path configDir;
    private static final Map<Path, FileSystem> OPEN_JAR_FS = new ConcurrentHashMap<>();

    public static void setConfigDir(Path dir) {
        configDir = dir;
    }

    @Override
    public String getPlatformName() {
        return "Forge-1.7.10-GTNH";
    }

    @Override
    public Path getConfigDir() {
        Path explicit = configDir;
        if (explicit != null) {
            return explicit;
        }
        return Paths.get("config");
    }

    @Override
    public boolean isModLoaded(String modId) {
        try {
            return Loader.isModLoaded(modId);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        try {
            Object flag = Launch.blackboard != null ? Launch.blackboard.get("fml.deobfuscatedEnvironment") : null;
            return Boolean.TRUE.equals(flag);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public String modVersion(String modId) {
        ModContainer container = findMod(modId);
        return container == null ? null : container.getVersion();
    }

    @Override
    public String modName(String modId) {
        ModContainer container = findMod(modId);
        return container == null ? null : container.getName();
    }

    @Override
    public List<String> modAuthors(String modId) {
        ModContainer container = findMod(modId);
        if (container == null || container.getMetadata() == null || container.getMetadata().authorList == null) {
            return List.of();
        }
        return List.copyOf(container.getMetadata().authorList);
    }

    @Override
    public Path modResource(String modId, String path) {
        if (path == null || path.isEmpty()) {
            return null;
        }
        String normalized = path.startsWith("/") ? path.substring(1) : path;
        ModContainer container = findMod(modId);
        if (container != null) {
            File source = container.getSource();
            if (source != null && source.exists()) {
                Path sourcePath = source.toPath();
                if (Files.isDirectory(sourcePath)) {
                    Path candidate = sourcePath.resolve(normalized);
                    if (Files.exists(candidate)) {
                        return candidate;
                    }
                } else if (Files.isRegularFile(sourcePath) && sourcePath.toString().endsWith(".jar")) {
                    Path inside = lookupInJar(sourcePath, normalized);
                    if (inside != null) {
                        return inside;
                    }
                }
            }
        }
        return lookupInClassLoader(normalized);
    }

    private static ModContainer findMod(String modId) {
        if (modId == null) {
            return null;
        }
        try {
            return Loader.instance().getIndexedModList().get(modId);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Path lookupInJar(Path jarFile, String normalized) {
        try {
            FileSystem fs = OPEN_JAR_FS.computeIfAbsent(jarFile.toAbsolutePath().normalize(), jar -> {
                URI uri = URI.create("jar:" + jar.toUri());
                try {
                    return FileSystems.newFileSystem(uri, Map.of());
                } catch (FileSystemAlreadyExistsException exists) {
                    return FileSystems.getFileSystem(uri);
                } catch (IOException e) {
                    throw new IllegalStateException("Cannot open jar filesystem: " + jar, e);
                }
            });
            Path candidate = fs.getPath("/" + normalized);
            return Files.exists(candidate) ? candidate : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static Path lookupInClassLoader(String normalized) {
        URL url = ForgePlatformHelper.class.getClassLoader().getResource(normalized);
        if (url == null) {
            return null;
        }
        try {
            URI uri = url.toURI();
            if ("file".equalsIgnoreCase(uri.getScheme())) {
                Path p = Paths.get(uri);
                return Files.exists(p) ? p : null;
            }
            if ("jar".equalsIgnoreCase(uri.getScheme())) {
                String spec = uri.getSchemeSpecificPart();
                int sep = spec.indexOf("!/");
                if (sep > 0) {
                    Path jarPath = Paths.get(URI.create(spec.substring(0, sep)));
                    return lookupInJar(jarPath, spec.substring(sep + 2));
                }
            }
        } catch (URISyntaxException | RuntimeException ignored) {
            return null;
        }
        return null;
    }
}
