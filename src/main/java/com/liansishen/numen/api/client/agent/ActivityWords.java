package com.liansishen.numen.api.client.agent;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.entity.EntityList;

import com.liansishen.numen.api.agent.loop.LoopStatus;
import com.liansishen.numen.api.client.chat.ChatDisplayModes;
import com.liansishen.numen.api.client.data.ClientNumenState;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.mind.DoingText;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.api.task.BodyHold;

/**
 * "她在干什么"翻成当前语言的话（1.7.10）。
 */
public final class ActivityWords {

    private static final Pattern REGISTRY_NAME = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_/.-]+");

    private ActivityWords() {}

    public static String text(LoopStatus.Doing doing) {
        LoopStatus.Doing local = new LoopStatus.Doing(
            doing.key(),
            doing.args().stream().map(ActivityWords::kindsNamed).toList());
        return ChatDisplayModes.current().toolText(DoingText.of(local, ClientMc::hasTranslation).getUnformattedText());
    }

    public static String text(Activity activity) {
        return text(new LoopStatus.Doing(activity.key(), activity.args()));
    }

    public static String now(UUID her) {
        BodyHold held = ClientNumenState.hold(her);
        if (held != null) {
            return text(held.activity());
        }
        LoopStatus.Doing doing = ClientCompanions.get(her).map(view -> view.status().activity()).orElse(null);
        return doing == null ? null : text(doing);
    }

    private static String kindsNamed(String word) {
        return REGISTRY_NAME.matcher(word).replaceAll(found -> {
            String raw = found.group();
            String shortName = raw.startsWith("minecraft:") ? raw.substring("minecraft:".length()) : raw;
            String key = "entity." + shortName + ".name";
            if (ClientMc.hasTranslation(key)) {
                return Matcher.quoteReplacement(ClientMc.i18n(key));
            }
            try {
                if (EntityList.stringToClassMapping.containsKey(shortName)) {
                    String capKey = "entity." + shortName + ".name";
                    if (ClientMc.hasTranslation(capKey)) {
                        return Matcher.quoteReplacement(ClientMc.i18n(capKey));
                    }
                }
            } catch (Throwable ignored) {
            }
            return Matcher.quoteReplacement(raw);
        });
    }
}
