package com.dwinovo.numen.api.scene;

import java.util.concurrent.CompletableFuture;

public interface ScenePainter {

    CompletableFuture<Shot> paint(String encodedScene, SceneRequest request);
}
