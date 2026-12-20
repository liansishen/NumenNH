package com.liansishen.numen.api.scene;

import java.util.List;

import com.liansishen.numen.api.agent.provider.Picture;

public record Shot(Picture picture, String facing, int sizeX, int sizeY, int sizeZ, List<Seen> inFrame,
    List<Seen> unlabelled, List<Seen> hidden, List<String> entitiesNotDrawn, List<String> blockEntitiesNotDrawn,
    int entitiesLeftOut, boolean partlyUnloaded) {

    public record Seen(String id, String name, boolean you) {}
}
