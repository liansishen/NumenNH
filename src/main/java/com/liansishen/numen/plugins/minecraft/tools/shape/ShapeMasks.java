package com.liansishen.numen.plugins.minecraft.tools.shape;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.block.Block;

import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.plugins.minecraft.build.BuildStates;

/**
 * 1.7.10 蒙版解析：支持 {@code #existing}、{@code #air}、{@code #solid}、{@code #fullcube}、
 * {@code #surface}/{@code #exposed}、{@code !}、{@code >}、{@code <}、{@code ~}、{@code %n}、
 * {@code ##family} 及逗号分隔的方块列表（可选 {@code [meta=n]}）。
 */
final class ShapeMasks {

    private ShapeMasks() {}

    @FunctionalInterface
    interface Mask {

        boolean test(LoadedBlocks world, int x, int y, int z);
    }

    static int reach(String text) {
        return text.contains(">") || text.contains("<") || text.contains("~") || text.contains("#surface")
            || text.contains("#exposed") ? 1 : 0;
    }

    static final Mask EXISTING = (w, x, y, z) -> !w.at(x, y, z).isAir();
    static final Mask AIR = (w, x, y, z) -> w.at(x, y, z).isAir();

    static Mask parse(String text) {
        List<Mask> all = new ArrayList<>();
        for (String component : text.trim().split(" +")) {
            if (!component.isEmpty()) {
                all.add(component(component));
            }
        }
        if (all.isEmpty()) {
            throw new IllegalArgumentException("'" + text + "' has no mask in it");
        }
        return (w, x, y, z) -> {
            for (Mask m : all) {
                if (!m.test(w, x, y, z)) {
                    return false;
                }
            }
            return true;
        };
    }

    private static Mask component(String c) {
        switch (c) {
            case "#existing":
                return EXISTING;
            case "#air":
                return AIR;
            case "#solid":
                return (w, x, y, z) -> w.at(x, y, z).getBlock().getMaterial().blocksMovement();
            case "#fullcube":
                return (w, x, y, z) -> {
                    Block b = w.at(x, y, z).getBlock();
                    return b.isOpaqueCube() && b.renderAsNormalBlock();
                };
            case "#exposed", "#surface":
                return (w, x, y, z) -> !w.at(x, y, z).isAir() && anyAround(AIR, w, x, y, z);
            default:
                break;
        }
        char first = c.charAt(0);
        if (first == '!') {
            Mask inner = rest(c);
            return (w, x, y, z) -> !inner.test(w, x, y, z);
        }
        if (first == '>' || first == '<') {
            Mask inner = c.length() > 1 ? rest(c) : EXISTING;
            int dy = first == '>' ? -1 : 1;
            return (w, x, y, z) -> inner.test(w, x, y + dy, z);
        }
        if (first == '~') {
            Mask inner = c.length() > 1 ? rest(c) : EXISTING;
            return (w, x, y, z) -> anyAround(inner, w, x, y, z);
        }
        if (first == '%') {
            double density;
            try {
                density = Integer.parseInt(c.substring(1)) / 100.0;
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("'" + c + "' is no chance: write % and a whole number, such as %25");
            }
            if (density < 0 || density > 1) {
                throw new IllegalArgumentException("'" + c + "' is no chance: it is between %0 and %100");
            }
            Random random = ShapeRandom.next();
            return (w, x, y, z) -> random.nextDouble() <= density;
        }
        if (first == '=') {
            throw new IllegalArgumentException("'" + c + "': an expression is not a mask here; pick the cells with "
                + "minecraft.shape.generate and a Lua function instead");
        }
        if (c.startsWith("##")) {
            List<Block> family = BlockPatterns.tag(c.substring(2));
            return (w, x, y, z) -> family.contains(w.at(x, y, z).getBlock());
        }
        if (c.startsWith("^[") || c.startsWith("^=[")) {
            throw new IllegalArgumentException("'" + c + "': blockstate property masks are not supported in 1.7.10");
        }
        return blocks(c);
    }

    private static Mask rest(String c) {
        if (c.length() < 2) {
            throw new IllegalArgumentException("'" + c + "' has nothing after it to apply to");
        }
        return component(c.substring(1));
    }

    private static boolean anyAround(Mask m, LoadedBlocks w, int x, int y, int z) {
        return m.test(w, x, y - 1, z) || m.test(w, x, y + 1, z) || m.test(w, x - 1, y, z) || m.test(w, x + 1, y, z)
            || m.test(w, x, y, z - 1) || m.test(w, x, y, z + 1);
    }

    private static Mask blocks(String c) {
        record Wanted(Block block, boolean matchMeta, int meta) {}
        List<Wanted> wanted = new ArrayList<>();
        for (String entry : BlockPatterns.split(c)) {
            boolean hasMeta = entry.contains("[") || entry.contains(":");
            BlockState17 parsed;
            try {
                parsed = BuildStates.parse(entry, false).blockState();
            } catch (IllegalArgumentException bad) {
                throw new IllegalArgumentException("'" + entry + "' is not a mask: " + bad.getMessage());
            }
            boolean matchMeta = entry.contains("[") || parsed.meta() != 0 || (hasMeta && entry.chars().filter(ch -> ch == ':').count() >= 2);
            wanted.add(new Wanted(parsed.getBlock(), matchMeta, parsed.meta()));
        }
        return (w, x, y, z) -> {
            BlockState17 s = w.at(x, y, z);
            for (Wanted want : wanted) {
                if (s.getBlock() == want.block() && (!want.matchMeta() || s.meta() == want.meta())) {
                    return true;
                }
            }
            return false;
        };
    }
}
