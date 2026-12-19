package com.dwinovo.numen.api.home;

import java.nio.file.Path;

import com.dwinovo.numen.api.store.Io;
import com.dwinovo.numen.api.store.Trees;

public record Home(Path dir, Io io) {

    public Path file(String name) {
        return this.dir.resolve(name);
    }

    public void delete() {
        this.io.write(() -> Trees.delete(this.dir));
    }
}
