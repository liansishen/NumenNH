package com.liansishen.numen.api.skin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.home.Home;
import com.liansishen.numen.api.store.Atomic;

public final class SkinCache {

    private final Home home;
    private final Map<SkinRef, SkinProfile> memory = new ConcurrentHashMap<>();

    public SkinCache(Home home) {
        this.home = home;
    }

    private Path file(SkinRef ref) {
        return home.file("skin-cache").resolve(ref + ".json");
    }

    public SkinProfile find(SkinRef ref) {
        SkinProfile cached = memory.get(ref);
        if (cached != null) {
            return cached;
        }
        Path file = file(ref);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            SkinProfile read = SkinProfile.read(Files.readString(file, StandardCharsets.UTF_8));
            memory.put(ref, read);
            return read;
        } catch (IOException | RuntimeException unreadable) {
            Constants.LOG.warn(
                "[numen-skin] the signature cache {} cannot be read, treated as unsigned: {}",
                file.getFileName(),
                unreadable.toString());
            return null;
        }
    }

    public void put(SkinRef ref, SkinProfile signed) {
        memory.put(ref, signed);
        String json = signed.write();
        home.io().write(() -> Atomic.write(file(ref), json));
    }
}
