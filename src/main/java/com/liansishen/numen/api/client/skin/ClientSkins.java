package com.liansishen.numen.api.client.skin;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.liansishen.numen.api.client.ClientMachines;
import com.liansishen.numen.api.client.agent.ClientCompanions;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.data.ModLanguageData.Keys;
import com.liansishen.numen.api.owner.Libraries;
import com.liansishen.numen.api.skin.SkinError;
import com.liansishen.numen.api.skin.SkinProfile;
import com.liansishen.numen.api.skin.SkinRef;
import com.liansishen.numen.api.skin.SkinSigning;
import com.liansishen.numen.api.skin.Wardrobe;
import com.liansishen.numen.shaded.gson.JsonObject;

/**
 * 客户端换皮肤的把手（1.7.10）。
 */
public final class ClientSkins {

    private static final Wardrobe.Dress SERVER = new Wardrobe.Dress() {

        @Override
        public void wear(UUID companion, SkinRef ref, SkinProfile skin, Consumer<String> answer) {
            JsonObject body = body(companion);
            body.addProperty("ref", ref.toString());
            body.addProperty("value", skin.value());
            body.addProperty("signature", skin.signature());
            ClientCompanions.library().request(
                Libraries.SKIN,
                Libraries.PUT,
                body,
                reply -> answer.accept(reply.ok() ? null : reply.problem()));
        }

        @Override
        public void takeOff(UUID companion, Consumer<String> answer) {
            ClientCompanions.library().request(
                Libraries.SKIN,
                Libraries.DELETE,
                body(companion),
                reply -> answer.accept(reply.ok() ? null : reply.problem()));
        }
    };

    private ClientSkins() {}

    private static JsonObject body(UUID companion) {
        JsonObject body = new JsonObject();
        body.addProperty("companion", companion.toString());
        return body;
    }

    public static long wear(UUID companion, SkinChoices.Choice choice, String arm, SkinSigning.Listener progress) {
        return ClientMachines.get().wardrobe().wear(companion, choice.name(), choice.png(), arm, SERVER, progress);
    }

    public static void takeOff(UUID companion, Consumer<String> answer) {
        SERVER.takeOff(companion, answer);
    }

    public static List<SkinSigning.Pending> pending() {
        return ClientMachines.get().wardrobe().pending();
    }

    public static void wearOnArrival(UUID companion, SkinChoices.Pick pick) {
        String name = pick.choice().name();
        try {
            long ticket = wear(companion, pick.choice(), pick.variant(), new SkinSigning.Listener() {

                @Override
                public void done(SkinSigning.Outcome outcome) {
                    if (!outcome.ok()) {
                        ClientMc.sendChat(McText.translatable(Keys.SKIN_NOT_WORN, name, outcome.problem().message()));
                    }
                }
            });
            if (ticket < 0) {
                ClientMc.sendChat(McText.translatable(Keys.SKIN_QUEUE_FULL, SkinSigning.MAX_PENDING));
            }
        } catch (SkinError unusable) {
            ClientMc.sendChat(McText.translatable(Keys.SKIN_NOT_WORN, name, unusable.message()));
        }
    }
}
