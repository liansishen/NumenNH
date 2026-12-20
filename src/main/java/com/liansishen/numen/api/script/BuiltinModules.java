package com.liansishen.numen.api.script;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Stream;

import com.liansishen.numen.api.agent.scope.Handle;
import com.liansishen.numen.api.agent.scope.Scope;
import com.liansishen.numen.api.library.LibraryKind;
import com.liansishen.numen.script.ScriptEngine;

public final class BuiltinModules {

    public record Builtin(String code, String summary) {}

    public static final String DIR = "modules";
    public static final LibraryKind KIND = LibraryKind.files(DIR, ScriptEngine.IN_USE.extension());

    private static final SortedMap<String, Builtin> MODULES = new TreeMap<>();

    private BuiltinModules() {}

    public static String classpath(String resourcePath) {
        String normalized = resourcePath.startsWith("/") ? resourcePath.substring(1) : resourcePath;
        try (InputStream in = BuiltinModules.class.getClassLoader().getResourceAsStream(normalized)) {
            if (in == null) {
                throw new IllegalStateException("Missing built-in Lua module resource: " + resourcePath);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read built-in Lua module resource: " + resourcePath, e);
        }
    }

    public static synchronized Handle bundle(Path root) {
        String ext = ScriptEngine.IN_USE.extension();
        Scope registered = new Scope();
        try (Stream<Path> spaces = Files.list(root)) {
            for (Path space : spaces.filter(Files::isDirectory).sorted().toList()) {
                try (Stream<Path> files = Files.list(space)) {
                    for (Path file : files.filter(p -> p.getFileName().toString().endsWith(ext)).sorted().toList()) {
                        String name = file.getFileName().toString();
                        name = name.substring(0, name.length() - ext.length());
                        String namespace = space.getFileName().toString();
                        registered.add(
                            register(
                                name.equals(namespace) ? namespace : namespace + "." + name,
                                Files.readString(file, StandardCharsets.UTF_8)));
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            registered.close();
            if (e instanceof IOException io) {
                throw new UncheckedIOException("cannot read the directory " + root, io);
            }
            throw (RuntimeException) e;
        }
        return registered;
    }

    public static synchronized Handle register(String name, String code) {
        ScriptEngine engine = ScriptEngine.IN_USE;
        String what = "built-in module " + name;
        String badName = Modules.problem(name);
        if (badName != null) {
            throw new IllegalArgumentException(what + " has a bad name: " + badName);
        }
        if (MODULES.containsKey(name)) {
            throw new IllegalArgumentException(
                what + " is registered twice — a name belongs to whoever registers it first");
        }
        String problem = engine.check(name, code);
        if (problem != null) {
            throw new IllegalArgumentException(what + " cannot be parsed: " + problem);
        }
        Builtin made = new Builtin(code, engine.summary(code));
        MODULES.put(name, made);
        return Handle.once(() -> {
            synchronized (BuiltinModules.class) {
                if (MODULES.get(name) == made) {
                    MODULES.remove(name);
                }
            }
        });
    }

    public static synchronized Builtin get(String name) {
        return MODULES.get(name);
    }

    public static synchronized SortedMap<String, Builtin> all() {
        return Collections.unmodifiableSortedMap(new TreeMap<>(MODULES));
    }
}
