package com.liansishen.numen.api.compat;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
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

    private static volatile int cachedItemRegistrySize = -1;
    private static volatile Map<String, Item> itemByLowerKey = Map.of();
    private static volatile int cachedBlockRegistrySize = -1;
    private static volatile Map<String, Block> blockByLowerKey = Map.of();

    private McRegistries() {}

    public static String normalizeRegistryKey(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        return raw.indexOf(':') >= 0 ? raw : "minecraft:" + raw;
    }

    public static Item findItem(String raw) {
        String key = normalizeRegistryKey(raw);
        if (key == null) {
            return null;
        }
        Item exact = GameData.getItemRegistry().getObject(key);
        if (exact != null) {
            return exact;
        }
        return itemLowerIndex().get(key.toLowerCase(Locale.ROOT));
    }

    public static Block findBlock(String raw) {
        String key = normalizeRegistryKey(raw);
        if (key == null) {
            return null;
        }
        if (AIR_ID.equalsIgnoreCase(key)) {
            return Blocks.air;
        }
        if (GameData.getBlockRegistry().containsKey(key)) {
            Block exact = GameData.getBlockRegistry().getObject(key);
            if (exact != null) {
                return exact;
            }
        }
        return blockLowerIndex().get(key.toLowerCase(Locale.ROOT));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Item> itemLowerIndex() {
        var registry = GameData.getItemRegistry();
        int size = registry.getKeys().size();
        Map<String, Item> current = itemByLowerKey;
        if (cachedItemRegistrySize == size && !current.isEmpty()) {
            return current;
        }
        synchronized (McRegistries.class) {
            size = registry.getKeys().size();
            if (cachedItemRegistrySize == size && !itemByLowerKey.isEmpty()) {
                return itemByLowerKey;
            }
            Map<String, Item> rebuilt = new HashMap<>(size * 2);
            for (Object keyObj : registry.getKeys()) {
                if (keyObj == null) {
                    continue;
                }
                String key = String.valueOf(keyObj);
                Item item = registry.getObject(key);
                if (item != null) {
                    rebuilt.putIfAbsent(key.toLowerCase(Locale.ROOT), item);
                }
            }
            Map<String, Item> view = Collections.unmodifiableMap(rebuilt);
            itemByLowerKey = view;
            cachedItemRegistrySize = size;
            return view;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Block> blockLowerIndex() {
        var registry = GameData.getBlockRegistry();
        int size = registry.getKeys().size();
        Map<String, Block> current = blockByLowerKey;
        if (cachedBlockRegistrySize == size && !current.isEmpty()) {
            return current;
        }
        synchronized (McRegistries.class) {
            size = registry.getKeys().size();
            if (cachedBlockRegistrySize == size && !blockByLowerKey.isEmpty()) {
                return blockByLowerKey;
            }
            Map<String, Block> rebuilt = new HashMap<>(size * 2);
            for (Object keyObj : registry.getKeys()) {
                if (keyObj == null) {
                    continue;
                }
                String key = String.valueOf(keyObj);
                Block block = registry.getObject(key);
                if (block != null && (block != Blocks.air || AIR_ID.equalsIgnoreCase(key))) {
                    rebuilt.putIfAbsent(key.toLowerCase(Locale.ROOT), block);
                }
            }
            Map<String, Block> view = Collections.unmodifiableMap(rebuilt);
            blockByLowerKey = view;
            cachedBlockRegistrySize = size;
            return view;
        }
    }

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
