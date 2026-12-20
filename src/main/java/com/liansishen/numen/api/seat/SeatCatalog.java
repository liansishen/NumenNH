package com.liansishen.numen.api.seat;

import java.util.UUID;

import com.liansishen.numen.api.library.Fingerprint;
import com.liansishen.numen.api.sdk.ApiDocs;
import com.liansishen.numen.api.task.reflex.ReflexRegistry;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonObject;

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
