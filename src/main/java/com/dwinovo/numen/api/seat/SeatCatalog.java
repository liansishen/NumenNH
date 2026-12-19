package com.dwinovo.numen.api.seat;

import java.util.UUID;

import com.dwinovo.numen.api.library.Fingerprint;
import com.dwinovo.numen.api.sdk.ApiDocs;
import com.dwinovo.numen.api.task.reflex.ReflexRegistry;
import com.dwinovo.numen.shaded.gson.JsonArray;
import com.dwinovo.numen.shaded.gson.JsonObject;

final class SeatCatalog {

    private SeatCatalog() {}

    static JsonObject of(UUID companion) {
        JsonObject body = new JsonObject();
        JsonArray namespaces = new JsonArray();
        ApiDocs.namespaces(companion).forEach(namespaces::add);
        body.add("namespaces", namespaces);
        JsonArray instincts = new JsonArray();
        ReflexRegistry.descriptions().forEach(instincts::add);
        body.add("instincts", instincts);
        JsonObject catalog = new JsonObject();
        catalog.addProperty("version", Fingerprint.of(body.toString()));
        body.asMap().forEach(catalog::add);
        return catalog;
    }
}
