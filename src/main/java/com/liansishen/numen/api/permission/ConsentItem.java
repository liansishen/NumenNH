package com.liansishen.numen.api.permission;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.data.ModLanguageData;
import com.liansishen.numen.permission.Settings;
import com.liansishen.numen.permission.Verb;

public record ConsentItem(Verb kind, BlockPos pos, int entityId, String subject, Item icon, IChatComponent name,
    String key, String cause, IChatComponent shownCause, int count) {

    public static final int NO_ENTITY = -1;

    public ConsentItem {
        pos = pos == null ? null : pos.immutable();
    }

    public static ConsentItem settingsEdit(Verb verb, String change, IChatComponent shown) {
        return new ConsentItem(
            verb,
            null,
            NO_ENTITY,
            change,
            null,
            shown,
            "",
            "changes the owner's permission settings",
            McText.translatable(ModLanguageData.Keys.PERMISSION_SETTINGS_EDIT),
            1);
    }

    public Settings.Entry remembering() {
        return this.key.isEmpty() ? null : new Settings.Entry(this.kind, this.key);
    }

    public record Group(ConsentItem head, int count, List<BlockPos> cells) {

        public String text() {
            return this.head.kind.word() + ' ' + Listing.part(this.head.subject, this.count, this.cells) + ": "
                + this.head.cause;
        }
    }

    static ConsentItem of(Action action, Verdict verdict) {
        String key = action.key();
        return switch (action.kind()) {
            case ATTACK, USE_ENTITY -> {
                Entity entity = action.entity();
                boolean thisOne = entity instanceof EntityPlayerMP || !Owners.of(entity).isEmpty();
                String entityId = McRegistries.entityId(entity);
                IChatComponent shownName = thisOne ? McText.literal(entity.getCommandSenderName())
                    : McText.translatableWithFallback("entity." + entityId + ".name", entityId);
                yield new ConsentItem(
                    action.kind(),
                    null,
                    entity.getEntityId(),
                    Action.pathOf(entityId),
                    null,
                    shownName,
                    key,
                    verdict.cause(),
                    verdict.shown(),
                    1);
            }
            case DROP, USE_ITEM -> {
                Subject subject = Subject.of(action);
                yield new ConsentItem(
                    action.kind(),
                    null,
                    NO_ENTITY,
                    subject.id,
                    subject.icon,
                    subject.name,
                    key,
                    verdict.cause(),
                    verdict.shown(),
                    action.count());
            }
            default -> {
                Subject subject = Subject.of(action);
                yield new ConsentItem(
                    action.kind(),
                    action.pos(),
                    NO_ENTITY,
                    subject.id,
                    subject.icon,
                    subject.name,
                    key,
                    verdict.cause(),
                    verdict.shown(),
                    1);
            }
        };
    }

    public static List<ConsentItem> remembered(List<ConsentItem> items) {
        List<ConsentItem> out = new ArrayList<>();
        for (ConsentItem item : items) {
            if (item.remembering() != null && out.stream().noneMatch(seen -> seen.covers(item))) {
                out.add(item);
            }
        }
        return out;
    }

    public static List<Settings.Entry> rememberedEntries(List<ConsentItem> items) {
        return remembered(items).stream().map(ConsentItem::remembering).toList();
    }

    public static List<String> rememberedRows(List<ConsentItem> items) {
        return rememberedEntries(items).stream().map(entry -> entry.verb().word() + ' ' + entry.name()).toList();
    }

    public boolean covers(Action action) {
        return !this.key.isEmpty() && this.kind == action.kind() && action.names().contains(this.key);
    }

    public boolean covers(ConsentItem other) {
        return !this.key.isEmpty() && this.kind == other.kind && this.key.equals(other.key);
    }

    public static List<Group> listing(List<ConsentItem> items) {
        Map<String, List<ConsentItem>> groups = new LinkedHashMap<>();
        for (ConsentItem item : items) {
            String key = item.kind.word() + ' ' + item.subject + ' ' + item.name.getUnformattedText() + ' ' + item.cause
                + ' ' + item.shownCause.getUnformattedText();
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(item);
        }
        List<Group> out = new ArrayList<>();
        for (List<ConsentItem> group : groups.values()) {
            List<BlockPos> cells = new ArrayList<>();
            for (ConsentItem item : group) {
                if (item.pos != null) {
                    cells.add(item.pos);
                }
            }
            out.add(new Group(group.get(0), group.stream().mapToInt(ConsentItem::count).sum(), cells));
        }
        return out;
    }

    public static String listingText(List<ConsentItem> items) {
        List<String> texts = new ArrayList<>();
        for (Group group : listing(items)) {
            texts.add(group.text());
        }
        return String.join("; ", texts);
    }

    private record Subject(String id, Item icon, IChatComponent name) {

        static Subject of(Action action) {
            if (action.command() != null) {
                String line = "/" + action.command().line();
                return new Subject(line, null, McText.literal(line));
            }
            BlockState17 state = action.state();
            if (state != null && action.kind() != Verb.PLACE) {
                Item form = Item.getItemFromBlock(state.block());
                String blockId = McRegistries.blockId(state.block());
                return new Subject(
                    Action.pathOf(blockId),
                    form,
                    McText.translatableWithFallback(state.block().getUnlocalizedName() + ".name", blockId));
            }
            if (action.item() != null) {
                String itemId = McRegistries.itemId(action.item());
                return new Subject(
                    Action.pathOf(itemId),
                    action.item(),
                    McText.translatableWithFallback(action.item().getUnlocalizedName() + ".name", itemId));
            }
            return new Subject("block", null, McText.translatable(ModLanguageData.Keys.PERMISSION_A_BLOCK));
        }
    }
}
