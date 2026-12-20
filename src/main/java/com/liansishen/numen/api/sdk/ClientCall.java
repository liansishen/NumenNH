package com.liansishen.numen.api.sdk;

import java.util.UUID;

public final class ClientCall {

    private final UUID companion;
    private final ClientContext context;
    private final ApiFunction function;
    private final FnArgs args;

    ClientCall(UUID companion, ClientContext context, ApiFunction function, FnArgs args) {
        this.companion = companion;
        this.context = context;
        this.function = function;
        this.args = args;
    }

    public UUID companion() {
        return this.companion;
    }

    public ClientContext context() {
        return this.context;
    }

    public String lua() {
        return Call.of(this.function, this.args);
    }
}
