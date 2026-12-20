package com.liansishen.numen.api.seat;

import java.util.ArrayList;
import java.util.List;

import com.liansishen.numen.shaded.gson.JsonObject;

public record Catalog(String version, List<String> namespaces, List<String> instincts) {

    public static final Catalog EMPTY = new Catalog("", List.of(), List.of());

    public static Catalog fromJson(JsonObject o) {
        List<String> instincts = new ArrayList<>();
        o.getAsJsonArray("instincts").forEach(i -> instincts.add(i.getAsString()));
        List<String> namespaces = new ArrayList<>();
        o.getAsJsonArray("namespaces").forEach(n -> namespaces.add(n.getAsString()));
        return new Catalog(o.get("version").getAsString(), List.copyOf(namespaces), List.copyOf(instincts));
    }
}
