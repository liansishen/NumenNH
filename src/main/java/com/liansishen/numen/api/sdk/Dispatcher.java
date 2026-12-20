package com.liansishen.numen.api.sdk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.task.TaskDispatch;
import com.liansishen.numen.api.task.TaskRecord;
import com.liansishen.numen.api.task.TaskResult;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ApiReply;
import com.liansishen.numen.script.ErrorKind;
import com.liansishen.numen.script.Invocation;
import com.liansishen.numen.script.JsonValues;
import com.liansishen.numen.script.ScriptEngine;
import com.liansishen.numen.script.ScriptRun;
import com.liansishen.numen.shaded.gson.JsonElement;
import com.liansishen.numen.shaded.gson.JsonObject;

public final class Dispatcher {

    private Dispatcher() {}

    public static Invocation invocation(ScriptRun.Call call) {
        ApiFunction fn = ApiRegistry.function(call.table() + "." + call.name());
        if (fn == null) {
            throw new ApiError(
                ErrorKind.NO_FUNCTION,
                "there is no API function " + call.function(),
                "read what " + call.table() + " has: " + Call.help(call.table()));
        }
        FnArgs args = read(fn, call);
        return new Invocation(
            fn.table(),
            fn.name(),
            fn.fullName(),
            (JsonObject) JsonValues.toJson(fn.encode(args)));
    }

    private static FnArgs read(ApiFunction fn, ScriptRun.Call call) {
        try {
            return fn.decode(fn.named(call.args(), call.options()));
        } catch (ApiFunction.BadArgument bad) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                bad.getMessage() + "\nusage: " + ApiDocs.usage(fn),
                corrected(fn, call, bad));
        }
    }

    private static String corrected(ApiFunction fn, ScriptRun.Call call, ApiFunction.BadArgument bad) {
        ApiFunction.Param p = bad.param();
        if (bad.instead() == null || p == null) {
            return Call.help(fn.fullName());
        }
        int index = fn.positionals().indexOf(p);
        if (index >= 0 && index < call.args().size() && p.role() != ApiFunction.Role.REST) {
            List<Object> objects = new ArrayList<>(call.args());
            objects.set(index, bad.instead());
            return ScriptEngine.IN_USE.call(call.function(), objects, call.options());
        }
        if (p.role() == ApiFunction.Role.OPTION) {
            Map<String, Object> options = new LinkedHashMap<>(call.options());
            options.put(p.name(), bad.instead());
            return ScriptEngine.IN_USE.call(call.function(), call.args(), options);
        }
        if (p.role() == ApiFunction.Role.REST && call.args().size() == 1 + index) {
            List<Object> objects = new ArrayList<>(call.args());
            objects.set(index, bad.instead());
            return ScriptEngine.IN_USE.call(call.function(), objects, call.options());
        }
        return "write each of " + p.name() + " like " + ScriptEngine.IN_USE.value(bad.instead()) + ". "
            + Call.help(fn.fullName());
    }

    public static boolean runsOnServer(Invocation invocation) {
        return function(invocation).side() == ApiFunction.Side.SERVER;
    }

    public static void client(String function, JsonObject args, UUID companion, ClientContext context,
        Consumer<String> reply) {
        ApiFunction fn = ApiRegistry.function(function);
        if (fn == null || fn.side() != ApiFunction.Side.CLIENT) {
            reply.accept(
                ApiReply.error(ErrorKind.NO_FUNCTION, "there is no API function " + function + " on the client", null, null)
                    .toString());
            return;
        }
        FnArgs values = decodeOrReply(fn, args, reply);
        if (values == null) {
            return;
        }
        run(fn, () -> fn.invoke(new ClientCall(companion, context, fn, values), values), null, null, reply);
    }

    public static void serve(String function, JsonObject args, NumenPlayer her, UUID companion, String callId,
        Consumer<String> reply) {
        ApiFunction fn = ApiRegistry.function(function);
        if (fn == null || fn.side() != ApiFunction.Side.SERVER) {
            reply.accept(
                ApiReply.error(ErrorKind.NO_FUNCTION, "there is no API function " + function + " on the server", null, null)
                    .toString());
            return;
        }
        FnArgs values = decodeOrReply(fn, args, reply);
        if (values == null) {
            return;
        }
        run(fn, () -> fn.invoke(new ServerCall(her, companion, fn, values, callId), values), her, callId, reply);
    }

    public static String lua(Invocation invocation) {
        ApiFunction fn = function(invocation);
        return Call.of(fn, fn.decode(named(invocation.args())));
    }

    private static Map<String, Object> named(JsonObject args) {
        Map<String, Object> named = new LinkedHashMap<>();
        if (JsonValues.toJava(args) instanceof Map<?, ?> map) {
            map.forEach((k, v) -> named.put(String.valueOf(k), v));
        }
        return named;
    }

    private static FnArgs decodeOrReply(ApiFunction fn, JsonObject args, Consumer<String> reply) {
        try {
            return fn.decode(named(args));
        } catch (ApiFunction.BadArgument bad) {
            reply.accept(
                ApiReply.error(
                    ErrorKind.BAD_ARGUMENT,
                    bad.getMessage() + "\nusage: " + ApiDocs.usage(fn),
                    Call.help(fn.fullName()),
                    null).toString());
            return null;
        }
    }

    @FunctionalInterface
    private interface Body {

        Object run();
    }

    private static void run(ApiFunction fn, Body body, NumenPlayer her, String callId, Consumer<String> reply) {
        Object result;
        try {
            result = body.run();
        } catch (ApiError failed) {
            reply.accept(error(failed).toString());
            return;
        } catch (IllegalArgumentException wrong) {
            reply.accept(
                ApiReply.error(
                    ErrorKind.BAD_ARGUMENT,
                    wrong.getMessage() + "\nusage: " + ApiDocs.usage(fn),
                    Call.help(fn.fullName()),
                    null).toString());
            return;
        } catch (RuntimeException broke) {
            reply.accept(broke(fn, broke).toString());
            return;
        }
        switch (fn.kind()) {
            case VALUE -> reply.accept(value(fn, result).toString());
            case PENDING -> {
                Pending<?> pending = (Pending<?>) result;
                pending.whenDone(
                    v -> reply.accept(withStderr(value(fn, v), pending.stderr()).toString()),
                    failed -> reply.accept(error(failed).toString()));
            }
            case JOB -> accept(fn, (Job<?>) result, her, reply);
        }
    }

    private static void accept(ApiFunction fn, Job<?> job, NumenPlayer her, Consumer<String> reply) {
        TaskRecord<?> record = job.record();
        if (record == null) {
            reply.accept(value(fn, job.done()).toString());
            return;
        }
        record.calledAs(fn);
        TaskDispatch.setTask(
            her,
            record,
            refused -> reply.accept(failure(refused).toString()),
            () -> reply.accept(ApiReply.job(record.publicId()).toString()));
    }

    private static JsonObject withStderr(JsonObject reply, String stderr) {
        return stderr.isEmpty() ? reply : ApiReply.withStderr(reply, stderr);
    }

    private static JsonObject value(ApiFunction fn, Object value) {
        try {
            return ApiReply.value(JsonValues.toJson(fn.returns().encode(value)));
        } catch (RuntimeException unwritable) {
            return broke(fn, unwritable);
        }
    }

    private static JsonObject broke(ApiFunction fn, RuntimeException broke) {
        Constants.LOG.error("[numen-api] {} broke", fn.fullName(), broke);
        return ApiReply.error(ErrorKind.FAILED, fn.fullName() + " broke: " + broke, null, null);
    }

    private static JsonObject error(ApiError failed) {
        JsonElement data = failed.data() == null ? null : JsonValues.toJson(LuaCodecs.encode(failed.data()));
        return ApiReply.error(failed.kind(), failed.getMessage(), failed.hint(), data);
    }

    private static JsonObject failure(TaskResult result) {
        JsonElement data = result.value() == null ? null : JsonValues.toJson(LuaCodecs.encode(result.value()));
        return ApiReply.error(result.kind(), result.message(), result.hint(), data);
    }

    public static JsonObject ended(TaskResult result, ApiFunction fn) {
        return result.success() ? (fn == null ? ApiReply.value(null) : value(fn, result.value())) : failure(result);
    }

    private static ApiFunction function(Invocation invocation) {
        ApiFunction fn = ApiRegistry.function(invocation.function());
        if (fn == null) {
            throw new IllegalStateException("there is no API function " + invocation.function());
        }
        return fn;
    }
}
