package com.liansishen.numen.api.seat;

import java.util.UUID;

import com.liansishen.numen.mcp.rpc.RpcError;
import com.liansishen.numen.mcp.rpc.RpcException;
import com.liansishen.numen.shaded.gson.JsonElement;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonPrimitive;

final class Params {

    private Params() {}

    static UUID uuid(JsonObject params, String name) throws RpcException {
        String text = string(params, name);
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException notUuid) {
            throw invalid(name, "a UUID");
        }
    }

    static String string(JsonObject params, String name) throws RpcException {
        String text = optionalString(params, name);
        if (text == null || text.isBlank()) {
            throw invalid(name, "a non-blank string");
        }
        return text;
    }

    static String text(JsonObject params, String name) throws RpcException {
        String text = optionalString(params, name);
        if (text == null) {
            throw invalid(name, "a string");
        }
        return text;
    }

    static String optionalString(JsonObject params, String name) throws RpcException {
        JsonElement value = params.get(name);
        if (value == null || value.isJsonNull()) {
            return null;
        }
        if (value instanceof JsonPrimitive p && p.isString()) {
            return p.getAsString();
        }
        throw invalid(name, "a string");
    }

    static long integer(JsonObject params, String name, long absent) throws RpcException {
        JsonElement value = params.get(name);
        if (value == null || value.isJsonNull()) {
            return absent;
        }
        if (value instanceof JsonPrimitive p && p.isNumber()) {
            try {
                return p.getAsBigDecimal().longValueExact();
            } catch (ArithmeticException notWhole) {
                throw invalid(name, "an integer");
            }
        }
        throw invalid(name, "an integer");
    }

    static long requiredInteger(JsonObject params, String name) throws RpcException {
        if (params.get(name) == null || params.get(name).isJsonNull()) {
            throw invalid(name, "an integer");
        }
        return integer(params, name, 0);
    }

    static boolean bool(JsonObject params, String name, boolean absent) throws RpcException {
        JsonElement value = params.get(name);
        if (value == null || value.isJsonNull()) {
            return absent;
        }
        if (value instanceof JsonPrimitive p && p.isBoolean()) {
            return p.getAsBoolean();
        }
        throw invalid(name, "a boolean");
    }

    static JsonObject object(JsonObject params, String name) throws RpcException {
        if (params.get(name) instanceof JsonObject o) {
            return o;
        }
        throw invalid(name, "an object");
    }

    private static RpcException invalid(String name, String expected) {
        return new RpcException(RpcError.INVALID_PARAMS, "params." + name + " must be " + expected);
    }
}
