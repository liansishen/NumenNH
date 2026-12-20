package com.liansishen.numen.api.scene;

import com.liansishen.numen.api.network.Wire;
import com.liansishen.numen.shaded.gson.JsonObject;

public sealed interface SceneReply {

    int MAX_CHARS = Wire.MESSAGE_BYTES - 1024;

    record Delivered(String scene) implements SceneReply {}

    record Refused(String why) implements SceneReply {}

    static SceneReply fitting(String encoded) {
        return encoded.length() <= MAX_CHARS ? new Delivered(encoded)
            : new Refused("the scene is too big to send (" + encoded.length() + " characters, at most "
                + MAX_CHARS + "): ask for a smaller range");
    }

    default JsonObject toJson() {
        JsonObject json = new JsonObject();
        if (this instanceof Delivered delivered) {
            json.addProperty("scene", delivered.scene());
        } else if (this instanceof Refused refused) {
            json.addProperty("refused", refused.why());
        }
        return json;
    }

    static SceneReply fromJson(JsonObject json) {
        return json.has("refused") ? new Refused(json.get("refused").getAsString())
            : new Delivered(json.get("scene").getAsString());
    }
}
