package com.dwinovo.numen.api.compat;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.fluids.Fluid;

import cpw.mods.fml.common.registry.GameData;

/**
 * 1.7.10 注册表名称、GTNH {@code modid:name[@meta]} 键与维度标识统一助手。
 */
public final class McRegistries {

    public static final String AIR_ID = "minecraft:air";
    public static final String PLAYER_ID = "minecraft:player";

    private McRegistries() {}

    public static String itemId(Item item) {
        if (item == null) {
            return AIR_ID;
        }
        String name = GameData.getItemRegistry().getNameForObject(item);
        return name == null || name.isEmpty() ? AIR_ID : name;
    }

    public static String itemKey(ItemStack stack) {
        if (stack == null || stack.getItem() == null) {
            return AIR_ID;
        }
        Item item = stack.getItem();
        String id = itemId(item);
        int meta = stack.getItemDamage();
        if (meta == 0 || item.isDamageable()) {
            return id;
        }
        return id + "@" + meta;
    }

    public static String itemKeyAlwaysMeta(ItemStack stack) {
        if (stack == null || stack.getItem() == null) {
            return AIR_ID + "@0";
        }
        return itemId(stack.getItem()) + "@" + stack.getItemDamage();
    }

    public static String blockId(Block block) {
        if (block == null) {
            return AIR_ID;
        }
        String name = GameData.getBlockRegistry().getNameForObject(block);
        return name == null || name.isEmpty() ? AIR_ID : name;
    }

    public static String blockKey(Block block, int meta) {
        String id = blockId(block);
        return meta == 0 ? id : id + "@" + meta;
    }

    public static String fluidId(Fluid fluid) {
        if (fluid == null || fluid.getName() == null) {
            return "";
        }
        return fluid.getName();
    }

    public static String entityId(Entity entity) {
        if (entity == null) {
            return "unknown";
        }
        if (entity instanceof EntityPlayer) {
            return PLAYER_ID;
        }
        String name = EntityList.getEntityString(entity);
        return name == null || name.isEmpty() ? entity.getClass().getSimpleName() : name;
    }

    public static String dimensionKey(World world) {
        if (world == null || world.provider == null) {
            return "minecraft:overworld";
        }
        return dimensionKey(world.provider.dimensionId);
    }

    public static String dimensionKey(int dimId) {
        return switch (dimId) {
            case 0 -> "minecraft:overworld";
            case -1 -> "minecraft:the_nether";
            case 1 -> "minecraft:the_end";
            default -> "dim:" + dimId;
        };
    }

    public static int parseDimensionId(String key) {
        if (key == null || key.isEmpty()) {
            return 0;
        }
        return switch (key) {
            case "minecraft:overworld", "overworld", "0" -> 0;
            case "minecraft:the_nether", "the_nether", "nether", "-1" -> -1;
            case "minecraft:the_end", "the_end", "end", "1" -> 1;
            default -> {
                String raw = key.startsWith("dim:") ? key.substring(4) : key;
                try {
                    yield Integer.parseInt(raw.trim());
                } catch (NumberFormatException ignored) {
                    yield 0;
                }
            }
        };
    }
}
