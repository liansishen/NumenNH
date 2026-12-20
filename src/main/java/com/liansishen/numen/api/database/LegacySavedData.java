package com.liansishen.numen.api.database;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.home.Homes;

/**
 * 读取旧版 SavedData NBT 文件（{@code <world>/data/<name>.dat} 中的 {@code data} 子项）。
 */
public final class LegacySavedData {

    private static final String DATA_DIR = "data";
    private static final String SUFFIX = ".dat";
    private static final String PAYLOAD = "data";

    private final Path dir;

    public LegacySavedData(Path dir) {
        this.dir = dir;
    }

    public static LegacySavedData of(MinecraftServer server) {
        return new LegacySavedData(Homes.worldDirectory(server).resolve(DATA_DIR));
    }

    public Path file(String name) {
        return this.dir.resolve(name + SUFFIX);
    }

    public List<String> names(String prefix) {
        if (!Files.isDirectory(this.dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(this.dir)) {
            return files.map(file -> file.getFileName().toString())
                .filter(file -> file.startsWith(prefix) && file.endsWith(SUFFIX))
                .map(file -> file.substring(0, file.length() - SUFFIX.length()))
                .sorted()
                .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list the saved data in " + this.dir, e);
        }
    }

    public Optional<NBTTagCompound> read(String name) {
        Path file = file(name);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try (InputStream in = Files.newInputStream(file)) {
            NBTTagCompound root = CompressedStreamTools.readCompressed(in);
            return Optional.of(root.getCompoundTag(PAYLOAD));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the saved data " + file, e);
        }
    }
}
