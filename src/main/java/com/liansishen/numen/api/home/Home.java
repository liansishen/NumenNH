package com.liansishen.numen.api.home;

import java.nio.file.Path;

import com.liansishen.numen.api.store.Io;
import com.liansishen.numen.api.store.Trees;

public record Home(Path dir, Io io) {

    public Path file(String name) {
        return this.dir.resolve(name);
    }

    public void delete() {
        this.io.write(() -> Trees.delete(this.dir));
    }
}
