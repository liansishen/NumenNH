package com.liansishen.numen.api.owner;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.NumenPlugins;
import com.liansishen.numen.api.entity.CompanionRegistry;
import com.liansishen.numen.api.home.Homes;
import com.liansishen.numen.api.permission.PermissionLibrary;
import com.liansishen.numen.api.permission.PermissionStore;
import com.liansishen.numen.api.plugin.ClientMods;
import com.liansishen.numen.api.plugin.PluginRoster;
import com.liansishen.numen.api.skin.SkinDresser;
import com.liansishen.numen.api.skin.SkinError;
import com.liansishen.numen.api.skin.SkinFolder;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonElement;
import com.liansishen.numen.shaded.gson.JsonObject;

public final class Libraries {

    public static final String SKIN = "skin";
    public static final String SKIN_FILES = "skin-files";
    public static final String PERMISSION = "permission";
    public static final String PLUGIN = "plugin";
    public static final String LIST = "list";
    public static final String PUT = "put";
    public static final String DELETE = "delete";
    public static final String ENABLE = "enable";
    public static final String DISABLE = "disable";
    public static final String TIER = PermissionLibrary.TIER;
    public static final String PRESET = PermissionLibrary.PRESET;

    public interface Sources {

        List<UUID> companions(UUID owner);

        PermissionLibrary.Ground permission(UUID owner);

        boolean host(UUID owner);

        SkinDresser dresser();

        PluginRoster plugins();
    }

    public record Result(String entries, String problem, boolean shared) {}

    public static Libraries of(MinecraftServer server) {
        return of(server, SkinDresser.of(server));
    }

    public static Libraries of(MinecraftServer server, SkinDresser dresser) {
        return new Libraries(new Sources() {

            @Override
            public List<UUID> companions(UUID owner) {
                return CompanionRegistry.get(server).ownedBy(owner).stream().map(Map.Entry::getKey).toList();
            }

            @Override
            public PermissionLibrary.Ground permission(UUID owner) {
                return new PermissionLibrary.Ground() {

                    @Override
                    public PermissionStore store() {
                        return PermissionStore.of(server, owner);
                    }

                    @Override
                    public Map<UUID, String> companions() {
                        Map<UUID, String> out = new LinkedHashMap<>();
                        CompanionRegistry.get(server).ownedBy(owner).forEach(e -> out.put(e.getKey(), e.getValue().name()));
                        return out;
                    }
                };
            }

            @Override
            public boolean host(UUID owner) {
                return Homes.of(server).isHost(owner);
            }

            @Override
            public SkinDresser dresser() {
                return dresser;
            }

            @Override
            public PluginRoster plugins() {
                return NumenPlugins.roster();
            }
        });
    }

    private final Sources sources;

    public Libraries(Sources sources) {
        this.sources = sources;
    }

    private record Done(String problem, boolean shared) {

        static Done ok() {
            return new Done(null, false);
        }

        static Done problem(String problem) {
            return new Done(problem, false);
        }
    }

    public Result handle(UUID owner, boolean admin, String kind, String op, JsonObject body) {
        Done done = switch (kind) {
            case SKIN -> skin(owner, op, body);
            case PERMISSION -> permission(owner, op, body);
            case PLUGIN -> new Done(plugin(admin || sources.host(owner), op, body), true);
            case SKIN_FILES -> LIST.equals(op) ? Done.ok() : Done.problem("unknown operation");
            default -> Done.problem("unknown library");
        };
        return new Result(view(owner, admin, kind), done.problem(), done.shared() && done.problem() == null);
    }

    public String view(UUID owner, boolean admin, String kind) {
        JsonArray out = new JsonArray();
        switch (kind) {
            case SKIN -> {}
            case SKIN_FILES -> fileRows(owner, out);
            case PLUGIN -> pluginRows(admin || sources.host(owner), out);
            case PERMISSION -> out.addAll(PermissionLibrary.view(sources.permission(owner)));
            default -> {}
        }
        return out.toString();
    }

    private void fileRows(UUID owner, JsonArray out) {
        if (sources.host(owner)) {
            return;
        }
        SkinFolder folder = sources.dresser().folder();
        for (SkinFolder.Entry file : folder.list()) {
            JsonObject row = new JsonObject();
            row.addProperty("row", "file");
            row.addProperty("name", file.name());
            try {
                row.addProperty("png", Base64.getEncoder().encodeToString(folder.read(file.name())));
            } catch (SkinError unusable) {
                row.add("problem", skinProblem(unusable));
            }
            out.add(row);
        }
    }

    private static JsonObject skinProblem(SkinError error) {
        JsonObject problem = new JsonObject();
        problem.addProperty("code", error.code());
        JsonArray args = new JsonArray();
        error.args().forEach(args::add);
        problem.add("args", args);
        return problem;
    }

    private Done skin(UUID owner, String op, JsonObject body) {
        if (!PUT.equals(op) && !DELETE.equals(op)) {
            return Done.problem(SkinError.UNKNOWN);
        }
        UUID companion = ownedCompanion(owner, body);
        if (companion == null) {
            return Done.problem(SkinError.NOT_YOURS);
        }
        if (DELETE.equals(op)) {
            sources.dresser().takeOff(companion);
            return Done.ok();
        }
        try {
            sources.dresser().wear(companion, string(body, "ref"), string(body, "value"), string(body, "signature"));
            return Done.ok();
        } catch (SkinError refused) {
            Constants.LOG.warn("[numen-skin] refused the skin of {} for {}: {}", companion, owner, refused.getMessage());
            return Done.problem(refused.code());
        }
    }

    private Done permission(UUID owner, String op, JsonObject body) {
        if (LIST.equals(op)) {
            return Done.ok();
        }
        String problem = PermissionLibrary.write(sources.permission(owner), op, body).problem();
        return problem == null ? Done.ok() : Done.problem(problem);
    }

    private void pluginRows(boolean mayToggle, JsonArray out) {
        for (PluginRoster.Plugin plugin : sources.plugins().plugins()) {
            JsonObject row = new JsonObject();
            row.addProperty("id", plugin.id());
            row.addProperty("name", plugin.name());
            row.addProperty("version", plugin.version());
            JsonArray authors = new JsonArray();
            plugin.authors().forEach(authors::add);
            row.add("authors", authors);
            row.addProperty("target", plugin.target());
            row.addProperty("clientMod", ClientMods.isClientMod(plugin.id()));
            row.addProperty("source", plugin.source().name().toLowerCase(Locale.ROOT));
            row.addProperty("status", plugin.status().name().toLowerCase(Locale.ROOT));
            row.addProperty("reason", plugin.reason());
            row.addProperty("disabled", plugin.disabled());
            row.addProperty("pending", plugin.pending());
            row.addProperty("toggle", mayToggle);
            JsonObject adds = new JsonObject();
            plugin.adds().forEach((kind, n) -> adds.addProperty(kind.name().toLowerCase(Locale.ROOT), n));
            row.add("adds", adds);
            out.add(row);
        }
    }

    private String plugin(boolean mayToggle, String op, JsonObject body) {
        if (LIST.equals(op)) {
            return null;
        }
        if (!ENABLE.equals(op) && !DISABLE.equals(op)) {
            return "unknown operation";
        }
        if (!mayToggle) {
            return "only a server admin or the host may switch plugins";
        }
        return sources.plugins().setDisabled(string(body, "id"), DISABLE.equals(op));
    }

    private UUID ownedCompanion(UUID owner, JsonObject body) {
        String text = string(body, "companion");
        UUID companion;
        try {
            companion = text == null ? null : UUID.fromString(text);
        } catch (IllegalArgumentException notAUuid) {
            return null;
        }
        return companion != null && sources.companions(owner).contains(companion) ? companion : null;
    }

    private static String string(JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }
}
