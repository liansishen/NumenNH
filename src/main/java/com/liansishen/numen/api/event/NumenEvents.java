package com.liansishen.numen.api.event;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.CompanionEvent;
import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.inbox.EventClock;
import com.liansishen.numen.api.agent.inbox.EventQueue;
import com.liansishen.numen.api.agent.inbox.EventTypes;
import com.liansishen.numen.api.agent.loop.Program;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.CompanionEvents;
import com.liansishen.numen.api.entity.FakeClient;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Vigil;
import com.liansishen.numen.api.sdk.ApiFunction;
import com.liansishen.numen.api.sdk.Dispatcher;
import com.liansishen.numen.api.sdk.EntityLabel;
import com.liansishen.numen.api.sdk.Positions;
import com.liansishen.numen.api.task.TaskResult;
import com.liansishen.numen.script.ScriptCall;
import com.liansishen.numen.shaded.gson.JsonObject;

/**
 * <b>世界事件的唯一发出口。</b>
 *
 * <p>服务端专用，1.7.10 适配版。
 */
public final class NumenEvents {

    private NumenEvents() {}

    /** 把身体的假客户端消息与看护消失回调接到统一发出口。 */
    public static void installBodyHooks() {
        FakeClient.setServerMessageSink(NumenEvents::serverMessage);
        Vigil.setGoneSink(NumenEvents::gone);
    }

    public static void gotHungry(NumenPlayer companion, int foodLevel) {
        emit(
            companion,
            EventTypes.HUNGRY,
            null,
            "you are hungry (" + foodLevel + "/20) and you do not eat on your own — "
                + "eat something from your inventory, or go get food",
            true);
    }

    public static void inventoryFull(NumenPlayer companion, NumenPlayer.LeftBehind left) {
        String item = McRegistries.itemId(left.stack().getItem());
        emit(
            companion,
            EventTypes.INVENTORY_FULL,
            Map.of("item", item),
            "your backpack is full: " + item + " x" + left.stack().stackSize + " at "
                + Positions.literal(left.pos()) + " did not fit and stayed on the ground, "
                + "and anything else that does not stack onto what you carry stays on the ground too. Make room "
                + "by dropping what you can spare or by putting things into a chest; then pick up what is still on the ground.",
            true);
    }

    public static void advancementReward(NumenPlayer companion, String id, String title, String change) {
        emit(
            companion,
            EventTypes.ADVANCEMENT_REWARD,
            Map.of("id", id),
            "you completed the advancement \"" + title + "\" and its reward reached you: " + change,
            false);
    }

    public static void backpackHandled(NumenPlayer companion, EntityPlayerMP by, String change) {
        String who = EntityLabel.shown(by);
        emit(
            companion,
            EventTypes.BACKPACK_HANDLED,
            Map.of("by", who),
            who + " opened your backpack and moved things between it and their own inventory; what you carry changed by "
                + change,
            false);
    }

    public static void ownerHurt(NumenPlayer companion, EntityPlayerMP owner, String attacker,
        float hp, float maxHp, boolean urgent) {
        long distance = Math.round(companion.getDistanceToEntity(owner));
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("by", attacker);
        attrs.put("owner_hp", Math.round(hp) + "/" + Math.round(maxHp));
        attrs.put("distance", String.valueOf(distance));
        String text = urgent
            ? "your owner is in DANGER: " + attacker + " has them down to " + Math.round(hp)
                + "/" + Math.round(maxHp) + " HP, about " + distance
                + " blocks from you — decide now whether to go help"
            : "your owner just took a hit from " + attacker + " (" + Math.round(hp) + "/"
                + Math.round(maxHp) + " HP, about " + distance
                + " blocks from you) — they can likely handle it; your call";
        emit(companion, EventTypes.OWNER_HURT, attrs, text, urgent);
    }

    public static void died(NumenPlayer companion, String cause, String where) {
        emit(
            companion,
            EventTypes.DEATH,
            null,
            "You just died (" + cause.replace('<', '(').replace('>', ')') + "). " + where,
            true);
    }

    public static void removed(NumenPlayer companion, String reason) {
        emit(
            companion,
            EventTypes.REMOVED,
            null,
            "Your body was removed from the server by an admin or a plugin ("
                + reason.replace('<', '(').replace('>', ')')
                + "). This was not your owner's decision and not something you did wrong; since then you have not been in the world, "
                + "and you only come back when your owner summons you again. Your inventory and position are as they were.",
            true);
    }

    public static void orderedOffline(NumenPlayer companion) {
        emit(
            companion,
            EventTypes.OFFLINE,
            null,
            "Your owner sent you offline: you leave the world, with your inventory and position as they are, until your owner summons you again.",
            false);
    }

    public static void companionHurt(NumenPlayer companion, String attacker, float amount,
        float hp, float maxHp, double distance, String bearing) {
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("by", attacker);
        attrs.put("damage", number(amount));
        attrs.put("hp", Math.round(hp) + "/" + Math.round(maxHp));
        attrs.put("distance", String.valueOf(Math.round(distance)));
        attrs.put("bearing", bearing);
        String text = attacker + " hit you for " + number(amount) + " — you are at " + Math.round(hp)
            + "/" + Math.round(maxHp) + " HP, about " + Math.round(distance)
            + " blocks away to the " + bearing + "; decide now whether to fight back, fall back, or break line of sight";
        emit(companion, EventTypes.COMPANION_HURT, attrs, text, true);
    }

    public static void gone(NumenPlayer companion, Entity entity, EntityLivingBase killer) {
        String id = EntityLabel.shown(entity);
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("mob", id);
        boolean killed = killer != null || (entity instanceof EntityLivingBase living && living.getHealth() <= 0.0F);
        String text;
        if (killed) {
            attrs.put("reason", "killed");
            String by = killer == null ? null : killer == companion ? "you" : EntityLabel.shown(killer);
            if (by != null) {
                attrs.put("by", by);
            }
            text = id + " died" + (by == null ? "" : ", killed by " + by);
        } else {
            attrs.put("reason", "vanished");
            text = id + " vanished (despawned, picked up or otherwise removed)";
        }
        emit(companion, EventTypes.GONE, attrs, text, false);
    }

    private static String number(float amount) {
        return amount == Math.floor(amount) ? String.valueOf((int) amount) : String.valueOf(amount);
    }

    public static void serverMessage(NumenPlayer companion, String text, boolean overlay, int repeats, int window) {
        emit(
            companion,
            EventTypes.SERVER_MESSAGE,
            Map.of("where", overlay ? "action_bar" : "chat"),
            repeats == 0 ? text
                : text + " (said " + repeats + " more time" + (repeats == 1 ? "" : "s") + " in the last "
                    + window + "s)",
            false);
    }

    public static void taskFinished(NumenPlayer companion, String taskId, String tool,
        String status, TaskResult result, ApiFunction fn) {
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put(TASK_ID, taskId);
        attrs.put("task", tool);
        attrs.put(STATUS, status);
        emit(
            companion,
            EventTypes.TASK_FINISHED,
            attrs,
            result.message(),
            !"stopped".equals(status),
            Dispatcher.ended(result, fn));
        CompanionEvents.fire(
            CompanionEvent.TASK_FINISHED,
            new CompanionEvent.TaskFinished(companion, taskId, tool, status, result.message()));
    }

    public static EventQueue.Entry programEnded(long dayTime, String program, String description,
        Program.Outcome outcome, long now) {
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("program", program);
        attrs.put("description", description);
        return entry(
            dayTime,
            EventTypes.PROGRAM_ENDED,
            attrs,
            outcome.message(),
            now,
            outcome.ending().status() != ScriptCall.Status.STOPPED);
    }

    private static final List<Watcher> WATCHERS = new CopyOnWriteArrayList<>();

    @FunctionalInterface
    public interface Watcher {

        boolean takes(UUID companion, EventQueue.Entry entry);
    }

    public static void watch(Watcher watcher) {
        WATCHERS.add(watcher);
    }

    private static final List<BiConsumer<UUID, EventQueue.Entry>> DELIVERED = new CopyOnWriteArrayList<>();

    public static void onDelivered(BiConsumer<UUID, EventQueue.Entry> sink) {
        DELIVERED.add(sink);
    }

    private static final String TASK_ID = "id";
    private static final String STATUS = "status";
    private static final Pattern HEAD = Pattern.compile("^<event [^>]*>");
    private static final Pattern BODY = Pattern.compile("^<event [^>]*>(.*)</event>$", Pattern.DOTALL);

    public static ScriptCall.Finish finishOf(EventQueue.Entry entry) {
        if (!EventTypes.TASK_FINISHED.equals(entry.type())) {
            return null;
        }
        Matcher head = HEAD.matcher(entry.text());
        if (!head.find()) {
            return null;
        }
        String id = attribute(head.group(), TASK_ID);
        if (id == null) {
            return null;
        }
        Matcher body = BODY.matcher(entry.text());
        String status = attribute(head.group(), STATUS);
        return new ScriptCall.Finish(
            id,
            status == null ? "" : status,
            body.find() ? unescape(body.group(1)) : "",
            entry.result());
    }

    private static String attribute(String head, String name) {
        Matcher m = Pattern.compile(" " + name + "=\"([^\"]*)\"").matcher(head);
        return m.find() ? unescape(m.group(1)) : null;
    }

    private static final Pattern WRITTEN = Pattern.compile("<event kind=\"([^\"]*)\"([^>]*)>");
    private static final Pattern ATTRIBUTE = Pattern.compile(" ([A-Za-z_]+)=\"([^\"]*)\"");

    public static List<Map<String, String>> attributesOf(String text, String type) {
        List<Map<String, String>> out = new ArrayList<>();
        Matcher event = WRITTEN.matcher(text);
        while (event.find()) {
            if (!event.group(1).equals(type)) {
                continue;
            }
            Map<String, String> attrs = new LinkedHashMap<>();
            Matcher attr = ATTRIBUTE.matcher(event.group(2));
            while (attr.find()) {
                attrs.put(attr.group(1), unescape(attr.group(2)));
            }
            out.add(attrs);
        }
        return out;
    }

    public static void emit(NumenPlayer companion, String type, Map<String, String> attrs,
        String text, boolean urgent) {
        emit(companion, type, attrs, text, urgent, null);
    }

    private static void emit(NumenPlayer companion, String type, Map<String, String> attrs,
        String text, boolean urgent, JsonObject result) {
        MinecraftServer server = companion.mcServer;
        // 日循环时间戳在 1.7.10 中是 getWorldTime()（对应 1.21 getDayTime()）。
        long dayTime = server != null && server.worldServerForDimension(0) != null
            ? server.worldServerForDimension(0).getWorldTime()
            : 0L;
        EventQueue.Entry plain = entry(dayTime, type, attrs, text, System.currentTimeMillis(), urgent);
        EventQueue.Entry entry = new EventQueue.Entry(plain.type(), plain.text(), plain.ts(), plain.urgent(), result);
        UUID uuid = companion.getUniqueID();
        boolean taken = false;
        for (Watcher watcher : WATCHERS) {
            taken |= watcher.takes(uuid, entry);
        }
        if (!taken) {
            deliver(companion, entry);
        }
    }

    public static void deliver(NumenPlayer companion, EventQueue.Entry entry) {
        UUID uuid = companion.getUniqueID();
        DELIVERED.forEach(sink -> sink.accept(uuid, entry));
        Constants.LOG.info("[numen-event] {} kind={}{}", uuid, entry.type(), entry.urgent() ? " URGENT" : "");
    }

    public static EventQueue.Entry entry(long dayTime, String type, Map<String, String> attrs,
        String text, long now, boolean urgent) {
        requireWorldEvent(type);
        return new EventQueue.Entry(type, compose(dayTime, type, attrs, text), now, urgent);
    }

    public static void requireWorldEvent(String type) {
        if (!EventTypes.isRegistered(type)) {
            throw new IllegalArgumentException("event kind is not registered: " + type);
        }
        if (EventTypes.get(type).fromOwner()) {
            throw new IllegalArgumentException(
                type + " is not something that happens in the world and cannot be sent as an event");
        }
    }

    public static void requireClientInput(String type) {
        if (!EventTypes.QUERY.equals(type)) {
            requireWorldEvent(type);
        }
    }

    private static String compose(long dayTime, String type, Map<String, String> attrs, String text) {
        StringBuilder sb = new StringBuilder("<event kind=\"").append(type).append('"');
        sb.append(EventClock.stamp(dayTime));
        if (attrs != null) {
            for (Map.Entry<String, String> e : attrs.entrySet()) {
                sb.append(' ').append(e.getKey()).append("=\"").append(escape(e.getValue())).append('"');
            }
        }
        return sb.append('>').append(escapeText(text)).append("</event>").toString();
    }

    private static String escapeText(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public static String unescape(String s) {
        return s.replace("&quot;", "\"").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&");
    }

    public static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
