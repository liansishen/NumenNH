package com.liansishen.numen.api.task;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.liansishen.numen.api.agent.inbox.EventTypes;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.event.NumenEvents;

/**
 * 一条本能放开身体时的账。
 */
public final class ReflexAccount {

    private static final String REFLEX = "reflex";
    private static final String SINCE = "since";
    private static final String SECONDS = "seconds";
    private static final String DIED = "died";
    private static final String ICON = "icon";

    private ReflexAccount() {}

    public record Told(String reflex, long since, long seconds, String icon, Activity shown, boolean died) {}

    public static void finished(NumenPlayer companion, BodyHold held, String icon, Activity result, String outcome) {
        long now = companion.worldObj.getTotalWorldTime();
        boolean died = companion.isDead || companion.getHealth() <= 0.0F;
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put(REFLEX, held.reflex());
        attrs.put(SINCE, String.valueOf(held.since()));
        attrs.put(SECONDS, String.valueOf(Math.round((now - held.since()) / 20.0)));
        if (died) {
            attrs.put(DIED, "true");
        }
        attrs.put(ICON, icon);
        ActivityAttrs.put(attrs, result);
        String text = died ? outcome
            : outcome + " You are at " + Math.round(companion.getHealth()) + "/"
                + Math.round(companion.getMaxHealth()) + " HP.";
        NumenEvents.emit(companion, EventTypes.REFLEX, attrs, text, false);
    }

    public static List<Told> in(String text) {
        return NumenEvents.attributesOf(text, EventTypes.REFLEX).stream()
            .map(ReflexAccount::read)
            .filter(Objects::nonNull)
            .toList();
    }

    public static Told read(Map<String, String> attrs) {
        Activity shown = ActivityAttrs.read(attrs);
        String since = attrs.get(SINCE);
        String seconds = attrs.get(SECONDS);
        String icon = attrs.get(ICON);
        if (shown == null || icon == null || since == null || seconds == null
            || !since.matches("\\d{1,18}") || !seconds.matches("\\d{1,18}")) {
            return null;
        }
        return new Told(
            attrs.get(REFLEX),
            Long.parseLong(since),
            Long.parseLong(seconds),
            icon,
            shown,
            attrs.containsKey(DIED));
    }
}
