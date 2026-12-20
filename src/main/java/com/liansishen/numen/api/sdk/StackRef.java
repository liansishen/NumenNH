package com.liansishen.numen.api.sdk;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;
import com.liansishen.numen.script.ScriptType;

public record StackRef(Item item, Integer meta, String kind) {

    public StackRef(Item item, String kind) {
        this(item, null, kind);
    }

    public static StackRef of(Item item) {
        return new StackRef(item, null, null);
    }

    public static StackRef ofMeta(Item item, int meta) {
        return new StackRef(item, meta, null);
    }

    /**
     * 解析 {@code mod:item}、{@code mod:item:meta} 或 {@code mod:item@meta} 字符串。
     */
    public static StackRef parseString(String raw) {
        if (raw == null || raw.isEmpty()) {
            throw new BadValue("expected an item id like \"minecraft:log\" or \"gregtech:gt.metaitem.01:30013\"; got "
                + BadValue.given(raw));
        }
        String base = raw;
        Integer meta = null;
        int at = raw.lastIndexOf('@');
        if (at >= 0) {
            base = raw.substring(0, at);
            meta = parseMeta(raw.substring(at + 1), raw);
        } else {
            int firstColon = raw.indexOf(':');
            int lastColon = raw.lastIndexOf(':');
            if (firstColon >= 0 && lastColon > firstColon) {
                base = raw.substring(0, lastColon);
                meta = parseMeta(raw.substring(lastColon + 1), raw);
            }
        }
        Item item = Builtin.ITEM.decode(base);
        return new StackRef(item, meta, null);
    }

    private static int parseMeta(String text, String raw) {
        try {
            int val = Integer.parseInt(text);
            if (val < 0) {
                throw new BadValue("invalid negative meta in \"" + raw + "\"");
            }
            return val;
        } catch (NumberFormatException ignored) {
            throw new BadValue("invalid meta \"" + text + "\" in \"" + raw + "\"; expected a non-negative integer");
        }
    }

    public Stacks.Which in(InventoryPlayer inventory) {
        if (this.kind != null) {
            ItemStack there = Stacks.carried(inventory, this.item, this.kind)
                .orElseThrow(
                    () -> new ApiError(
                        ErrorKind.NOT_FOUND,
                        "you no longer carry the kind of " + McRegistries.itemId(this.item)
                            + " this entry of the inventory listing names. Read the listing again and pass the entry it returns",
                        null));
            return Stacks.Which.exactly(there);
        }
        return toWhich();
    }

    /** 不依赖背包，按物品与可选 meta 构造匹配器（适用于从容器取出等场景）。 */
    public Stacks.Which toWhich() {
        return this.meta != null ? Stacks.Which.ofMeta(this.item, this.meta) : Stacks.Which.of(this.item);
    }

    static final Codec<StackRef> CODEC = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.union(ScriptType.STRING, new ScriptType.Named("Stack"));
        }

        @Override
        public StackRef decode(Object value) {
            if (value instanceof String s) {
                return parseString(s);
            }
            Map<String, Object> entry = LuaCodecs.table(value);
            if (entry == null || !entry.containsKey("item")) {
                throw new BadValue(
                    "expected an item id (optionally with :meta or @meta), or one entry of the inventory listing; got "
                        + BadValue.given(value));
            }
            StackRef parsed;
            try {
                Object rawItem = entry.get("item");
                parsed = rawItem instanceof String s ? parseString(s) : of(Builtin.ITEM.decode(rawItem));
            } catch (BadValue bad) {
                throw bad.in("field 'item'");
            }
            Integer meta = parsed.meta;
            Object rawMeta = entry.get("meta");
            if (rawMeta != null) {
                try {
                    int m = Builtin.INTEGER.decode(rawMeta);
                    if (m < 0) {
                        throw new BadValue("expected a non-negative integer; got " + m);
                    }
                    meta = m;
                } catch (BadValue bad) {
                    throw bad.in("field 'meta'");
                }
            }
            Object kind = entry.get("kind");
            try {
                return new StackRef(parsed.item, meta, kind == null ? null : Builtin.STRING.decode(kind));
            } catch (BadValue bad) {
                throw bad.in("field 'kind'");
            }
        }

        @Override
        public Object encode(StackRef value) {
            String baseId = (String) Builtin.ITEM.encode(value.item);
            String id = value.meta != null ? baseId + ":" + value.meta : baseId;
            if (value.kind == null && value.meta == null) {
                return id;
            }
            if (value.kind == null) {
                return id;
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("item", baseId);
            if (value.meta != null) {
                out.put("meta", value.meta);
            }
            out.put("kind", value.kind);
            return out;
        }
    };
}
