package com.dwinovo.numen.api.sdk;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.dwinovo.numen.api.compat.McRegistries;
import com.dwinovo.numen.api.entity.Stacks;
import com.dwinovo.numen.script.ApiError;
import com.dwinovo.numen.script.ErrorKind;
import com.dwinovo.numen.script.ScriptType;

public record StackRef(Item item, String kind) {

    public static StackRef of(Item item) {
        return new StackRef(item, null);
    }

    public Stacks.Which in(InventoryPlayer inventory) {
        if (this.kind == null) {
            return Stacks.Which.of(this.item);
        }
        ItemStack there = Stacks.carried(inventory, this.item, this.kind)
            .orElseThrow(
                () -> new ApiError(
                    ErrorKind.NOT_FOUND,
                    "you no longer carry the kind of " + McRegistries.itemId(this.item)
                        + " this entry of the inventory listing names. Read the listing again and pass the entry it returns",
                    null));
        return Stacks.Which.exactly(there);
    }

    static final Codec<StackRef> CODEC = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.union(ScriptType.STRING, new ScriptType.Named("Stack"));
        }

        @Override
        public StackRef decode(Object value) {
            if (value instanceof String) {
                return of(Builtin.ITEM.decode(value));
            }
            Map<String, Object> entry = LuaCodecs.table(value);
            if (entry == null || !entry.containsKey("item")) {
                throw new BadValue(
                    "expected an item you carry: its id, or one entry of the inventory listing; got "
                        + BadValue.given(value));
            }
            Item item;
            try {
                item = Builtin.ITEM.decode(entry.get("item"));
            } catch (BadValue bad) {
                throw bad.in("field 'item'");
            }
            Object kind = entry.get("kind");
            try {
                return new StackRef(item, kind == null ? null : Builtin.STRING.decode(kind));
            } catch (BadValue bad) {
                throw bad.in("field 'kind'");
            }
        }

        @Override
        public Object encode(StackRef value) {
            Object id = Builtin.ITEM.encode(value.item);
            if (value.kind == null) {
                return id;
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("item", id);
            out.put("kind", value.kind);
            return out;
        }
    };
}
