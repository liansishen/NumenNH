package com.liansishen.numen.api.seat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;

import com.liansishen.numen.api.contact.Roster;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.program.ProgramRunner;
import com.liansishen.numen.api.scene.SceneReply;
import com.liansishen.numen.api.scene.SceneRequest;
import com.liansishen.numen.api.task.Timers;
import com.liansishen.numen.shaded.gson.JsonObject;

public interface SeatWorld {

    Executor main();

    boolean mayOpen(UUID player, UUID companion);

    SeatState state(UUID companion);

    long gameTime();

    long dayTime();

    ProgramRunner programs();

    default void occupancyChanged(UUID companion) {}

    boolean owns(UUID companion, UUID person);

    JsonObject catalog(UUID companion);

    Timers timers();

    Roster roster(Map<UUID, String> people);

    SceneReply scene(UUID companion, SceneRequest request);

    Database database();
}
