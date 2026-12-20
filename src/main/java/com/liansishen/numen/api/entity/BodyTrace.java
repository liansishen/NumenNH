package com.liansishen.numen.api.entity;

import java.nio.file.Path;

import com.liansishen.numen.api.agent.trace.TraceRecorder;
import com.liansishen.numen.api.agent.trace.TraceRecorders;
import com.liansishen.numen.api.home.Home;
import com.liansishen.numen.api.home.Homes;
import com.liansishen.numen.shaded.gson.JsonObject;

public final class BodyTrace {

    private final TraceRecorder recorder;

    private BodyTrace(NumenPlayer her) {
        if (TraceRecorders.recording()) {
            Home home = Homes.of(her.mcServer).companion(her.getUniqueID());
            this.recorder = new TraceRecorder(home.dir(), home.io(), her.getUniqueID());
        } else {
            this.recorder = null;
        }
    }

    public static BodyTrace of(NumenPlayer her) {
        return her.state(BodyTrace.class, () -> new BodyTrace(her));
    }

    public void event(String type, JsonObject body) {
        if (recorder != null) {
            recorder.event(type, body);
        }
    }

    public Path file() {
        return recorder == null ? null : recorder.file();
    }
}
