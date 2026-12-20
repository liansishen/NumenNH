package com.dwinovo.numen.plugins.minecraft.build;

import net.minecraft.block.Block;
import net.minecraft.block.BlockBed;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockFarmland;
import net.minecraft.block.BlockFlowerPot;
import net.minecraft.block.BlockPistonExtension;
import net.minecraft.block.BlockPistonMoving;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.nbt.NBTTagCompound;

import com.dwinovo.numen.api.compat.BlockPos;
import com.dwinovo.numen.api.compat.BlockState17;
import com.dwinovo.numen.api.compat.Direction;
import com.dwinovo.numen.api.compat.McRegistries;

import cpw.mods.fml.common.registry.GameData;

/**
 * 1.7.10 方块文本解析、规范化与建造合法性收口（支持 {@code modid:block[@meta]} 及 {@code [meta=N]}）。
 */
public final class BuildStates {

    private BuildStates() {}

    public record Resolved(BlockState17 state, Item item, String label) {}

    public record ParsedBlock(BlockState17 blockState, NBTTagCompound nbt) {}

    public static Resolved resolve(String written) {
        String trimmed = written.trim();
        BlockState17 state = parse(trimmed, false).blockState();
        String no = unbuildableReason(state);
        if (no != null) {
            throw new IllegalArgumentException(trimmed + " — " + no);
        }
        Item item = materialItem(state.getBlock());
        String base = stripProps(trimmed);
        int colon = base.indexOf(':');
        String label = colon >= 0 ? base.substring(colon + 1) : base;
        return new Resolved(state, item, label);
    }

    public static ParsedBlock parse(String written, boolean allowNbt) {
        String s = written == null ? "" : written.trim();
        if (s.isEmpty()) {
            throw new IllegalArgumentException("empty block specification");
        }
        int braceIdx = s.indexOf('{');
        if (braceIdx >= 0) {
            s = s.substring(0, braceIdx).trim();
        }
        int meta = 0;
        int bracketIdx = s.indexOf('[');
        if (bracketIdx >= 0) {
            int endBracket = s.indexOf(']', bracketIdx);
            if (endBracket > bracketIdx) {
                String props = s.substring(bracketIdx + 1, endBracket);
                for (String part : props.split(",")) {
                    String[] kv = part.split("=", 2);
                    if (kv.length == 2 && "meta".equals(kv[0].trim())) {
                        try {
                            meta = Integer.parseInt(kv[1].trim()) & 15;
                        } catch (NumberFormatException bad) {
                            throw new IllegalArgumentException(written + " — invalid meta value: " + kv[1].trim());
                        }
                    }
                }
            }
            s = s.substring(0, bracketIdx).trim();
        }
        int atIdx = s.lastIndexOf('@');
        if (atIdx > 0) {
            try {
                meta = Integer.parseInt(s.substring(atIdx + 1).trim()) & 15;
                s = s.substring(0, atIdx).trim();
            } catch (NumberFormatException ignored) {}
        }
        String key = s.contains(":") ? s : "minecraft:" + s;
        Block block = lookupBlock(key);
        if (block == null) {
            throw new IllegalArgumentException(written.trim() + " — Unknown block type '" + key + "'");
        }
        return new ParsedBlock(BlockState17.of(block, meta), null);
    }

    private static Block lookupBlock(String key) {
        Block direct = GameData.getBlockRegistry().getObject(key);
        if (direct != null && (direct != Blocks.air || "minecraft:air".equals(key))) {
            return direct;
        }
        return null;
    }

    private static String stripProps(String s) {
        int b = s.indexOf('[');
        if (b >= 0) {
            s = s.substring(0, b);
        }
        int a = s.lastIndexOf('@');
        if (a > 0) {
            s = s.substring(0, a);
        }
        return s.trim();
    }

    public static String written(BlockState17 state) {
        return McRegistries.blockKey(state.getBlock(), state.meta());
    }

    public static BlockPos otherHalfOf(BlockPos pos, BlockState17 state) {
        if (state == null) {
            return null;
        }
        Block block = state.getBlock();
        int meta = state.meta();
        if (block instanceof BlockDoor && (meta & 8) == 0) {
            return pos.above();
        }
        if (block instanceof BlockBed && (meta & 8) == 0) {
            int dir = meta & 3;
            Direction facing = switch (dir) {
                case 0 -> Direction.SOUTH;
                case 1 -> Direction.WEST;
                case 2 -> Direction.NORTH;
                default -> Direction.EAST;
            };
            return pos.relative(facing);
        }
        return null;
    }

    public static BlockState17 normalize(BlockState17 state) {
        if (state == null) {
            return null;
        }
        if (state.is(Blocks.cauldron)) {
            return BlockState17.of(Blocks.cauldron, 0);
        }
        if (state.is(Blocks.leaves) || state.is(Blocks.leaves2)) {
            return BlockState17.of(state.getBlock(), state.meta() | 4);
        }
        return state;
    }

    public static Item materialItem(Block block) {
        if (block instanceof BlockFarmland) {
            return Item.getItemFromBlock(Blocks.dirt);
        }
        return Item.getItemFromBlock(block);
    }

    public static String noItemReason(Block block) {
        String id = McRegistries.blockId(block);
        if (block instanceof BlockFlowerPot) {
            return id + " has no item of its own: place a flower_pot and plant in it by hand";
        }
        return id + " has no item of its own: no item places it directly, it forms from another block or by growing";
    }

    public static String unbuildableReason(BlockState17 state) {
        if (state == null) {
            return null;
        }
        if (state.getBlock() instanceof BlockPistonExtension || state.getBlock() instanceof BlockPistonMoving) {
            return "a piston head belongs to an extended piston, not to a build";
        }
        return null;
    }
}
