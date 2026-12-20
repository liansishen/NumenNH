package com.liansishen.numen.api.skin;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

public record SkinProfile(String variant, String value, String signature, byte[] png) {

    public static final String VARIANT_CLASSIC = "classic";
    public static final String VARIANT_SLIM = "slim";

    public SkinProfile {
        variant = VARIANT_SLIM.equals(variant) ? VARIANT_SLIM : VARIANT_CLASSIC;
        value = value == null ? "" : value;
        signature = signature == null ? "" : signature;
        png = png == null ? new byte[0] : png;
    }

    public boolean signed() {
        return !value.isBlank();
    }

    public static SkinProfile read(String json) {
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        return new SkinProfile(
            string(o, "variant"),
            string(o, "value"),
            string(o, "signature"),
            string(o, "png").isEmpty() ? null : Base64.getDecoder().decode(string(o, "png")));
    }

    public String write() {
        JsonObject o = new JsonObject();
        o.addProperty("variant", variant);
        o.addProperty("value", value);
        o.addProperty("signature", signature);
        if (png.length > 0) {
            o.addProperty("png", Base64.getEncoder().encodeToString(png));
        }
        return o.toString();
    }

    public record Textures(String url, String variant) {}

    public static Textures texturesOf(String value) {
        try {
            JsonObject root = JsonParser
                .parseString(new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8))
                .getAsJsonObject();
            JsonObject skin = root.getAsJsonObject("textures").getAsJsonObject("SKIN");
            boolean slim = skin.has("metadata") && skin.getAsJsonObject("metadata").has("model")
                && "slim".equals(skin.getAsJsonObject("metadata").get("model").getAsString());
            return new Textures(skin.get("url").getAsString(), slim ? VARIANT_SLIM : VARIANT_CLASSIC);
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    private static String string(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }
}
