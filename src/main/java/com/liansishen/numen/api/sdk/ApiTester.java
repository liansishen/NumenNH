package com.liansishen.numen.api.sdk;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.liansishen.numen.api.agent.loop.Program;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.program.CallObserver;
import com.liansishen.numen.api.program.ClientTransport;
import com.liansishen.numen.api.program.ServerPrograms;
import com.liansishen.numen.api.script.BuiltinModules;
import com.liansishen.numen.api.script.Modules;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ApiReply;
import com.liansishen.numen.script.ErrorKind;
import com.liansishen.numen.script.JsonValues;
import com.liansishen.numen.script.ScriptCall;
import com.liansishen.numen.script.ScriptCatalog;
import com.liansishen.numen.script.ScriptEngine;
import com.liansishen.numen.script.ScriptRun;
import com.liansishen.numen.shaded.gson.JsonElement;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

public final class ApiTester {

    private ApiTester() {}

    public record Lint(String where, String problem) {

        @Override
        public String toString() {
            return this.where + ": " + this.problem;
        }
    }

    public record Text(String where, String body) {}

    public static List<Lint> lint() {
        List<Lint> out = new ArrayList<>();
        Modules factory = Modules.factory();
        ScriptCatalog catalog = ApiRegistry.catalog(factory);
        for (ApiFunction fn : ApiRegistry.functions()) {
            String where = fn.fullName();
            if (fn.summary().isBlank()) {
                out.add(new Lint(where, "no one-line summary (@Fn(\"...\"))"));
            }
            for (ApiFunction.Param p : fn.params()) {
                if (p.doc() == null) {
                    out.add(new Lint(where, "argument " + p.name() + " has no @Doc"));
                }
            }
            if (fn.examples().isEmpty()) {
                out.add(new Lint(where, "no @Example"));
            }
            for (String example : fn.examples()) {
                String problem = exampleProblem(fn, example, catalog);
                if (problem != null) {
                    out.add(new Lint(where, "the example `" + example + "` " + problem));
                }
            }
            for (String related : fn.seeAlso()) {
                if (ApiRegistry.function(related) == null && !ApiDocs.written(factory).containsKey(related)) {
                    out.add(new Lint(where, "@SeeAlso names " + related + ", which is no function"));
                }
            }
        }
        ScriptEngine engine = ScriptEngine.IN_USE;
        BuiltinModules.all().forEach((name, module) -> {
            String broken = engine.checkModule(name, module.code(), catalog);
            if (broken != null) {
                out.add(new Lint("module " + name, broken));
            }
            if (module.summary() == null) {
                out.add(
                    new Lint("module " + name, "no first comment line saying what it does (" + engine.comment("...") + ")"));
            }
            for (ScriptEngine.Defined fn : engine.functions(name, module.code())) {
                if (engine.summaryOf(fn).isEmpty()) {
                    out.add(new Lint("module " + name, "the function " + fn.name() + " has no comment above it"));
                }
            }
        });
        return out;
    }

    private static String exampleProblem(ApiFunction fn, String example, ScriptCatalog catalog) {
        ScriptEngine.Reading reading;
        try {
            reading = ScriptEngine.IN_USE.calls(fn.fullName(), example, catalog);
        } catch (IllegalArgumentException unreadable) {
            return "does not read: " + unreadable.getMessage();
        }
        if (reading.error() != null) {
            return "stops: " + reading.error();
        }
        boolean here = false;
        for (ScriptRun.Call call : reading.calls()) {
            String problem = callProblem(call);
            if (problem != null) {
                return problem;
            }
            here |= call.function().equals(fn.fullName());
        }
        return here ? null : "does not call " + fn.fullName();
    }

    private static String callProblem(ScriptRun.Call call) {
        if (ApiRegistry.function(call.table() + "." + call.name()) == null) {
            return null;
        }
        try {
            Dispatcher.invocation(call);
            return null;
        } catch (ApiError wrong) {
            return "calls " + call.function() + " wrongly: " + wrong.getMessage().split("\n")[0];
        }
    }

    private static final Pattern SPAN = Pattern.compile("`([^`\n]+)`");
    private static final Pattern CALL = Pattern.compile(
        "^(?:local\\s+[A-Za-z_][A-Za-z0-9_]*\\s*=\\s*)?([a-z][a-z0-9_]*)\\.([A-Za-z_][A-Za-z0-9_]*)(?:\\.([A-Za-z_][A-Za-z0-9_]*))?\\s*\\(");
    private static final Pattern MENTION = Pattern
        .compile("^([a-z][a-z0-9_]*)(?:\\.([A-Za-z_][A-Za-z0-9_]*))(?:\\.([A-Za-z_][A-Za-z0-9_]*))?$");

    public static List<Lint> lint(List<Text> texts) {
        List<Lint> out = new ArrayList<>();
        Modules factory = Modules.factory();
        ScriptCatalog catalog = ApiRegistry.catalog(factory);
        for (Text text : texts) {
            for (String code : written(text.body())) {
                String problem = writtenProblem(code, catalog, factory);
                if (problem != null) {
                    out.add(new Lint(text.where(), "`" + code.split("\n")[0] + "` " + problem));
                }
            }
        }
        return out;
    }

    static List<String> written(String text) {
        List<String> found = new ArrayList<>();
        boolean fenced = false;
        boolean lua = false;
        StringBuilder block = new StringBuilder();
        StringBuilder prose = new StringBuilder();
        for (String raw : text.split("\n", -1)) {
            String line = raw.strip();
            if (line.startsWith("```")) {
                if (fenced && lua && !block.isEmpty()) {
                    found.add(block.toString().stripTrailing());
                }
                lua = !fenced && line.equals("```lua");
                fenced = !fenced;
                block.setLength(0);
                continue;
            }
            if (fenced && lua) {
                block.append(raw).append('\n');
            } else if (!fenced) {
                prose.append(raw).append('\n');
            }
        }
        Matcher m = SPAN.matcher(prose);
        Modules factory = Modules.factory();
        while (m.find()) {
            String span = m.group(1).strip();
            Matcher call = CALL.matcher(span);
            if (call.find() && namespaced(call.group(1), factory) || MENTION.matcher(span).matches()) {
                found.add(span);
            }
        }
        return found;
    }

    private static boolean namespaced(String name, Modules factory) {
        return ApiRegistry.namespaces().contains(name)
            || factory.names().stream().anyMatch(n -> n.equals(name) || n.startsWith(name + "."));
    }

    private static String writtenProblem(String code, ScriptCatalog catalog, Modules factory) {
        Matcher mention = MENTION.matcher(code);
        if (mention.matches()) {
            boolean known = ApiRegistry.function(code) != null || ApiRegistry.library(code) != null
                || factory.get(code) != null || ApiDocs.written(factory).containsKey(code);
            return known || !namespaced(mention.group(1), factory) ? null : "names " + code + ", which does not exist";
        }
        ScriptEngine.Reading reading;
        try {
            reading = ScriptEngine.IN_USE.calls("written", code, catalog);
        } catch (IllegalArgumentException unreadable) {
            return "does not read: " + unreadable.getMessage();
        }
        if (reading.calls().isEmpty() && reading.error() != null) {
            return "stops: " + reading.error();
        }
        for (ScriptRun.Call call : reading.calls()) {
            String problem = callProblem(call);
            if (problem != null) {
                return problem;
            }
        }
        return null;
    }

    public record Run(Program.Outcome outcome, List<String> replies) {

        public boolean ok() {
            return this.outcome.ending().status() == ScriptCall.Status.OK;
        }

        public String message() {
            return this.outcome.message();
        }

        public JsonElement returned() {
            return this.outcome.returned() == null ? null : JsonValues.toJson(this.outcome.returned());
        }

        public JsonObject lastReply() {
            return this.replies.isEmpty() ? null
                : JsonParser.parseString(this.replies.getLast()).getAsJsonObject();
        }
    }

    private static final ClientTransport NO_TRANSPORT = new ClientTransport() {

        @Override
        public void request(Request request, Consumer<String> done) {
            done.accept(
                ApiReply.error(
                    ErrorKind.FAILED,
                    "no owner client is seated in ApiTester",
                    null,
                    null).toString());
        }

        @Override
        public void cancel(String callId) {}
    };

    public static Run run(NumenPlayer her, UUID companion, String code) {
        return run(her, companion, code, Modules.factory());
    }

    public static Run run(NumenPlayer her, UUID companion, String code, Modules modules) {
        return run(her, companion, code, modules, NO_TRANSPORT);
    }

    public static Run run(NumenPlayer her, UUID companion, String code, Modules modules, ClientTransport clients) {
        List<String> replies = new CopyOnWriteArrayList<>();
        AtomicReference<Program.Outcome> result = new AtomicReference<>();
        ServerPrograms.run(
            her,
            companion,
            companion,
            new ServerPrograms.Request("test-" + UUID.randomUUID(), code, "Run a test program", modules, true),
            clients,
            new CallObserver() {

                @Override
                public void replied(String callId, String reply) {
                    replies.add(reply);
                }
            },
            () -> {},
            result::set);
        while (result.get() == null) {
            boolean idle = ServerPrograms.idle(companion);
            int ran = ServerPrograms.pump();
            if (idle && ran == 0 && result.get() == null) {
                break;
            }
            Thread.onSpinWait();
        }
        if (result.get() == null) {
            throw new IllegalStateException(
                "the program did not end at once: it waits for a body job or an answer; run it in a GameTest");
        }
        return new Run(result.get(), List.copyOf(replies));
    }
}
