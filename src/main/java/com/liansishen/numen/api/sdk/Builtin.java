package com.liansishen.numen.api.sdk;

import java.util.regex.Pattern;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.script.ScriptType;

final class Builtin {

    private static final Pattern ID_PART = Pattern.compile("[A-Za-z0-9_./|-]+");

    private Builtin() {}

    static String validateId(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        int colon = raw.indexOf(':');
        if (colon < 0) {
            return ID_PART.matcher(raw).matches() ? "minecraft:" + raw : null;
        }
        if (raw.indexOf(':', colon + 1) >= 0) {
            return null;
        }
        String ns = raw.substring(0, colon);
        String path = raw.substring(colon + 1);
        if (ns.isEmpty() || path.isEmpty() || !ID_PART.matcher(ns).matches() || !ID_PART.matcher(path).matches()) {
            return null;
        }
        return ns + ":" + path;
    }

    static ResourceLocation parseId(String raw) {
        String key = validateId(raw);
        if (key == null) {
            return null;
        }
        int colon = key.indexOf(':');
        return new ResourceLocation(key.substring(0, colon), key.substring(colon + 1));
    }

    static final Codec<String> STRING = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.STRING;
        }

        @Override
        public String decode(Object value) {
            if (value instanceof String s) {
                return s;
            }
            throw new BadValue("expected a string; got " + BadValue.given(value));
        }

        @Override
        public Object encode(String value) {
            return value;
        }
    };

    static final Codec<Integer> INTEGER = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.INTEGER;
        }

        @Override
        public Integer decode(Object value) {
            long whole = whole(value);
            if (whole != (int) whole) {
                throw new BadValue(
                    "expected an integer within " + Integer.MIN_VALUE + " to " + Integer.MAX_VALUE + "; got "
                        + BadValue.given(value));
            }
            return (int) whole;
        }

        @Override
        public Object encode(Integer value) {
            return (long) value;
        }
    };

    static final Codec<Long> LONG = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.INTEGER;
        }

        @Override
        public Long decode(Object value) {
            return whole(value);
        }

        @Override
        public Object encode(Long value) {
            return value;
        }
    };

    static final Codec<Double> DOUBLE = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.NUMBER;
        }

        @Override
        public Double decode(Object value) {
            if (value instanceof Number n) {
                return n.doubleValue();
            }
            throw new BadValue("expected a number; got " + BadValue.given(value));
        }

        @Override
        public Object encode(Double value) {
            return value;
        }
    };

    static final Codec<Boolean> BOOLEAN = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.BOOLEAN;
        }

        @Override
        public Boolean decode(Object value) {
            if (value instanceof Boolean b) {
                return b;
            }
            throw new BadValue("expected true or false; got " + BadValue.given(value));
        }

        @Override
        public Object encode(Boolean value) {
            return value;
        }
    };

    static final Codec<Void> NOTHING = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.NOTHING;
        }

        @Override
        public Void decode(Object value) {
            return null;
        }

        @Override
        public Object encode(Void value) {
            return null;
        }
    };

    static final Codec<ResourceLocation> ID = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.STRING;
        }

        @Override
        public ResourceLocation decode(Object value) {
            if (!(value instanceof String s)) {
                throw new BadValue(
                    "expected an id like \"minecraft:log\" (minecraft: may be left out); got " + BadValue.given(value));
            }
            ResourceLocation id = parseId(s);
            if (id == null) {
                throw new BadValue("\"" + s + "\" is not a valid id: letters, digits, _ - . / | and at most one :");
            }
            return id;
        }

        @Override
        public Object encode(ResourceLocation value) {
            return value.toString();
        }
    };

    static final Codec<Item> ITEM = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.STRING;
        }

        @Override
        public Item decode(Object value) {
            if (!(value instanceof String s)) {
                throw new BadValue(
                    "expected an id like \"minecraft:log\" (minecraft: may be left out); got " + BadValue.given(value));
            }
            String key = validateId(s);
            if (key == null) {
                throw new BadValue("\"" + s + "\" is not a valid id: letters, digits, _ - . / | and at most one :");
            }
            Item item = McRegistries.findItem(key);
            if (item == null) {
                throw new BadValue("there is no item " + key);
            }
            return item;
        }

        @Override
        public Object encode(Item value) {
            return McRegistries.itemId(value);
        }
    };

    static final Codec<Block> BLOCK = new Codec<>() {

        @Override
        public ScriptType type() {
            return ScriptType.STRING;
        }

        @Override
        public Block decode(Object value) {
            if (!(value instanceof String s)) {
                throw new BadValue(
                    "expected an id like \"minecraft:log\" (minecraft: may be left out); got " + BadValue.given(value));
            }
            String key = validateId(s);
            if (key == null) {
                throw new BadValue("\"" + s + "\" is not a valid id: letters, digits, _ - . / | and at most one :");
            }
            Block block = McRegistries.findBlock(key);
            if (block == null) {
                throw new BadValue("there is no block " + key);
            }
            return block;
        }

        @Override
        public Object encode(Block value) {
            return McRegistries.blockId(value);
        }
    };

    private static long whole(Object value) {
        if (value instanceof Long l) {
            return l;
        }
        if (value instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue())
            && Math.abs(n.doubleValue()) < 9.0e15) {
            return (long) n.doubleValue();
        }
        throw new BadValue("expected a whole number; got " + BadValue.given(value));
    }
}
