package com.liansishen.numen.api.agent.request;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.agent.inbox.EventClock;
import com.liansishen.numen.api.agent.loop.HaltReason;
import com.liansishen.numen.api.agent.loop.LoopEvent;
import com.liansishen.numen.api.describe.Descriptions;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.StackLabel;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.EntityLabel;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.script.ScriptEngine;

/**
 * 每一轮临时挂在请求里的 {@code <runtime_state>}，全部现算不入会话历史。
 */
public final class RuntimeState {

    private final UUID entityUuid;
    private final Supplier<NumenPlayer> her;
    private final Supplier<BodySnapshot> body;
    private final Supplier<String> ownerLanguage;
    private final LongSupplier dayTime;
    private final Supplier<List<RunningProgram>> programs;

    private CurrentTask currentTask;

    private record CurrentTask(String id, String tool, String describe, Activity activity, long sinceMs,
        boolean standing) {}

    public record RunningProgram(String programId, String description, long sinceMs, int calls, String claimedTask) {}

    public RuntimeState(UUID entityUuid, Supplier<NumenPlayer> her, Supplier<BodySnapshot> body,
        Supplier<String> ownerLanguage, LongSupplier dayTime, Supplier<List<RunningProgram>> programs) {
        this.entityUuid = entityUuid;
        this.her = her;
        this.body = body;
        this.ownerLanguage = ownerLanguage;
        this.dayTime = dayTime;
        this.programs = programs;
    }

    public void onCurrentTask(TaskReport p) {
        if (p.isIdle()) {
            currentTask = null;
            return;
        }
        currentTask = new CurrentTask(
            p.taskId(),
            p.tool(),
            p.describe(),
            p.activity(),
            System.currentTimeMillis() - p.elapsedMs(),
            p.standing());
    }

    public void on(LoopEvent event) {
        if (event instanceof LoopEvent.Halted halted
            && (halted.reason() == HaltReason.OWNER_STOP || halted.reason() == HaltReason.DISCONNECT)) {
            currentTask = null;
        }
    }

    public boolean bodyTaskRunning() {
        return currentTask != null;
    }

    public boolean bodyOnFiniteTask() {
        return currentTask != null && !currentTask.standing();
    }

    public Activity activity() {
        return currentTask == null ? null : currentTask.activity();
    }

    public String xml() {
        BodySnapshot snapshot = body.get();
        String content = nowXml() + selfXml() + ownerXml() + currentTaskXml() + runningProgramXml()
            + inventoryXml(snapshot) + stateXml() + heldXml(snapshot) + nearbyXml(snapshot);
        String xml = content.isEmpty() ? "" : "<runtime_state>" + content + "</runtime_state>";
        Constants.LOG.debug("[numen-ctx#{}] runtime_state → {}", entityUuid, xml);
        return xml;
    }

    private String nowXml() {
        return "<now" + EventClock.stamp(dayTime.getAsLong()) + "/>";
    }

    private String selfXml() {
        NumenPlayer body = her.get();
        return body == null ? "" : "<you>" + text(EntityLabel.shown(body)) + "</you>";
    }

    private String ownerXml() {
        String language = ownerLanguage.get();
        return language == null ? "" : "<owner language=\"" + xml(language) + "\"/>";
    }

    private String currentTaskXml() {
        CurrentTask task = currentTask;
        if (task == null) {
            return "";
        }
        long elapsed = Math.max(0, System.currentTimeMillis() - task.sinceMs()) / 1000;
        String tail = task.standing()
            ? "This is a STANDING job — it has no finish line and will NEVER send a "
                + "task_finished event. It keeps running until something replaces it."
            : programs.get().stream().anyMatch(running -> task.id().equals(running.claimedTask()))
                ? "This background call is ACTIVE; the program that started it is waiting for it, and how it ends "
                    + "goes into that program's receipt."
                : "This background call is ACTIVE and will send a task_finished event when it ends.";
        return "<current_task id=\"" + xml(task.id()) + "\" tool=\""
            + xml(task.tool()) + "\" state=\"running\" standing=\"" + task.standing()
            + "\" elapsed_s=\"" + elapsed
            + "\">" + xml(truncate(task.describe(), 600)) + ". "
            + tail + "</current_task>";
    }

    private String runningProgramXml() {
        StringBuilder out = new StringBuilder();
        for (RunningProgram running : programs.get()) {
            long elapsed = Math.max(0, System.currentTimeMillis() - running.sinceMs()) / 1000;
            out.append("<running_program id=\"").append(xml(running.programId())).append("\" started_s=\"")
                .append(elapsed).append("\" calls=\"").append(running.calls()).append("\">")
                .append(xml(truncate(running.description(), 200))).append("</running_program>");
        }
        return out.toString();
    }

    private BodySnapshot inventoryRenderedFrom;
    private String inventoryRendered = "";
    private boolean inventoryMissingLogged;

    private String inventoryXml(BodySnapshot snapshot) {
        if (snapshot == null || !snapshot.loaded()) {
            if (!inventoryMissingLogged) {
                inventoryMissingLogged = true;
                Constants.LOG.info(
                    "[numen-inv] {} has no inventory block in the request ({})",
                    entityUuid,
                    snapshot == null ? "no snapshot has been received" : "the body is not loaded");
            }
            return "";
        }
        inventoryMissingLogged = false;
        if (snapshot == inventoryRenderedFrom) {
            return inventoryRendered;
        }
        inventoryRendered = renderInventory(snapshot, her.get());
        inventoryRenderedFrom = snapshot;
        Constants.LOG.info(
            "[numen-inv] inventory block in the request: {} chars, snapshot received {}ms ago",
            inventoryRendered.length(),
            System.currentTimeMillis() - snapshot.receivedAtMs());
        return inventoryRendered;
    }

    private String stateXml() {
        NumenPlayer self = her.get();
        if (self == null) {
            return "";
        }
        Map<String, Object> state = Descriptions.everyTurn(Questions.ENTITY, self, self);
        return state.isEmpty() ? "" : "<state>" + ScriptEngine.IN_USE.display(state) + "</state>";
    }

    private String heldXml(BodySnapshot snapshot) {
        if (snapshot == null || !snapshot.loaded() || snapshot.hold() == null) {
            return "";
        }
        return "<body_held>" + xml(snapshot.hold().sentence())
            + " Anything you start waits until your body is yours again.</body_held>";
    }

    private String nearbyXml(BodySnapshot snapshot) {
        if (snapshot == null || !snapshot.loaded()) {
            return "";
        }
        return snapshot.nearby().xml();
    }

    static String renderInventory(BodySnapshot snapshot, NumenPlayer her) {
        TreeMap<String, Integer> totals = new TreeMap<>();
        for (Stacks.Kind kind : Stacks.kinds(snapshot.items())) {
            totals.merge(StackLabel.of(her, kind.sample()), kind.count(), Integer::sum);
        }
        StringBuilder items = new StringBuilder();
        totals.forEach((label, count) -> {
            if (items.length() > 0) {
                items.append(", ");
            }
            items.append(text(label)).append(" x").append(count);
        });
        long empty = snapshot.items().stream().filter(Stacks::isEmpty).count();
        return "<inventory>Everything your body carries right now, totalled across all 36 backpack "
            + "slots — trust it and do not spend a call to rediscover it. "
            + "Stacks of one item that differ (a shulker box with contents, another potion) are listed apart, "
            + "each with what is known about it after its id, as a JSON object (minecraft:shulker_box{\"contents\":{...}}); "
            + "the entry of that stack in the inventory listing has the same fields. "
            + "Naming only the item picks the one in your main hand, else the first slot; passing its entry of "
            + "the inventory listing picks that one. "
            + "A newer result wins over this."
            + "\ncarrying=" + (items.length() == 0 ? "nothing" : items)
            + "\nempty slots=" + empty + " of " + snapshot.items().size()
            + "\nholding (already counted above)=main " + describe(her, snapshot.mainHand())
            + ", off " + describe(her, snapshot.offhand())
            + "</inventory>";
    }

    private static String describe(NumenPlayer her, ItemStack stack) {
        return Stacks.isEmpty(stack) ? "(empty)" : text(StackLabel.of(her, stack));
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    private static String xml(String value) {
        return text(value).replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static String text(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;");
    }
}
