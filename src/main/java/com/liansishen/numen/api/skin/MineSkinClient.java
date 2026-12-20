package com.liansishen.numen.api.skin;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import com.liansishen.numen.shaded.gson.JsonElement;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

public final class MineSkinClient {

    public record Signed(String value, String signature) {}

    public static final String KEY_SERVICE = "mineskin";

    private static final String SERVICE = "MineSkin";
    private static final String GENERATE_URL = "https://api.mineskin.org/v2/generate";
    private static final Duration TIMEOUT = Duration.ofSeconds(40);

    private MineSkinClient() {}

    public static Signed generate(byte[] png, String variant, String apiKey) {
        String boundary = "numenskin" + Long.toHexString(System.nanoTime());
        HttpRequest.Builder request = HttpRequest.newBuilder()
            .uri(URI.create(GENERATE_URL))
            .timeout(TIMEOUT)
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .header("Accept", "application/json")
            .header("User-Agent", "numen-companion-mod (github.com/liansishen)")
            .POST(HttpRequest.BodyPublishers.ofByteArray(multipart(boundary, png, variant)));
        if (apiKey != null && !apiKey.isBlank()) {
            request.header("Authorization", "Bearer " + apiKey.strip());
        }
        try {
            return parse(ProxiedHttp.client().send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw SkinError.of(e, SkinError.NETWORK, SERVICE);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw SkinError.of(e, SkinError.INTERRUPTED);
        }
    }

    private static byte[] multipart(String boundary, byte[] png, String variant) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream(png.length + 512);
            String head = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"variant\"\r\n\r\n" + variant + "\r\n"
                + "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"visibility\"\r\n\r\nunlisted\r\n"
                + "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n";
            out.write(head.getBytes(StandardCharsets.UTF_8));
            out.write(png);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static Signed parse(HttpResponse<String> resp) {
        if (resp.statusCode() == 429) {
            throw SkinError.rateLimited(SERVICE, retryAfter(resp));
        }
        JsonObject root;
        try {
            root = JsonParser.parseString(resp.body()).getAsJsonObject();
        } catch (RuntimeException e) {
            throw SkinError.of(SkinError.REPLY_BAD, SERVICE);
        }
        if (root.has("skin") && root.get("skin").isJsonObject()) {
            JsonObject tex = root.getAsJsonObject("skin");
            if (tex.has("texture") && tex.get("texture").isJsonObject()) {
                JsonObject data = tex.getAsJsonObject("texture");
                if (data.has("data") && data.get("data").isJsonObject()) {
                    JsonObject d = data.getAsJsonObject("data");
                    if (d.has("value")) {
                        return new Signed(
                            d.get("value").getAsString(),
                            d.has("signature") ? d.get("signature").getAsString() : "");
                    }
                }
            }
        }
        if (root.has("data") && root.get("data").isJsonObject()) {
            JsonObject data = root.getAsJsonObject("data");
            if (data.has("texture") && data.get("texture").isJsonObject()) {
                JsonObject t = data.getAsJsonObject("texture");
                if (t.has("value")) {
                    return new Signed(
                        t.get("value").getAsString(),
                        t.has("signature") ? t.get("signature").getAsString() : "");
                }
            }
        }
        String why = firstError(root);
        throw why.isEmpty() ? SkinError.of(SkinError.REPLY_MISSING, SERVICE)
            : SkinError.http(SERVICE, resp.statusCode(), why);
    }

    private static int retryAfter(HttpResponse<String> resp) {
        try {
            return resp.headers().firstValue("Retry-After").map(v -> Integer.parseInt(v.strip())).orElse(0);
        } catch (NumberFormatException notSeconds) {
            return 0;
        }
    }

    private static String firstError(JsonObject root) {
        if (root.has("errors") && root.get("errors").isJsonArray()
            && !root.getAsJsonArray("errors").isEmpty()) {
            JsonElement e = root.getAsJsonArray("errors").get(0);
            if (e.isJsonObject() && e.getAsJsonObject().has("message")) {
                return e.getAsJsonObject().get("message").getAsString();
            }
        }
        if (root.has("error") && root.get("error").isJsonPrimitive()) {
            return root.get("error").getAsString();
        }
        if (root.has("message") && root.get("message").isJsonPrimitive()) {
            return root.get("message").getAsString();
        }
        return "";
    }
}
