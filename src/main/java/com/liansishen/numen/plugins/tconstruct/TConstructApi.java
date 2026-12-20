package com.liansishen.numen.plugins.tconstruct;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Example;
import com.liansishen.numen.api.sdk.Fn;
import com.liansishen.numen.api.sdk.Omitted;
import com.liansishen.numen.api.sdk.Positional;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.sdk.StackRef;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

import tconstruct.library.TConstructRegistry;
import tconstruct.library.tools.ToolMaterial;
import tconstruct.library.weaponry.IAmmo;

/**
 * 匠魂 Lua API：查看工具完整耐久、部件材质、强化词条与属性。
 */
public final class TConstructApi {

    private static final String[] MATERIAL_KEYS = { "Head", "Handle", "Accessory", "Extra" };
    private static final String[] MODIFIER_KEYS = {
        "Lapis", "Redstone", "Diamond", "Emerald", "Moss", "Necrotic",
        "Quartz", "Lava", "Silk Touch", "Piston", "Fiery", "ModSmite",
        "ModAntiSpider", "Beheading", "BaneOfArthropods", "AutoSmelt",
        "Fortify", "Flux", "Energy"
    };

    private TConstructApi() {}

    public record InspectArgs(
        @Doc("The Tinkers tool to inspect (item id or inventory entry).")
        @Omitted("inspect the item in your main hand")
        @Positional Optional<StackRef> item) {}

    @Doc("Detailed stats of a Tinkers' Construct tool.")
    public record ToolDetails(
        String item,
        String name,
        long durabilityUsed,
        long durabilityMax,
        long durabilityRemaining,
        boolean broken,
        boolean unbreakable,
        int reinforcedLevel,
        int harvestLevel,
        double miningSpeed,
        int attackDamage,
        int modifiersLeft,
        Map<String, String> materials,
        List<String> modifiers,
        Optional<String> ammo,
        Optional<Long> energy,
        Optional<Long> maxEnergy) {}

    @Fn("Inspect a Tinkers' Construct tool in full: real durability, broken state, reinforced level, harvest level, mining speed, attack damage, part materials, and modifiers.")
    @Example("local t = tconstruct.inspect_tool()\nprint(t.name, t.durability_remaining, t.durability_max)")
    @Example("tconstruct.inspect_tool(\"TConstruct:hammer\")")
    public static ToolDetails inspectTool(ServerCall call, InspectArgs args) {
        NumenPlayer her = call.her();
        ItemStack stack;
        if (args.item().isPresent()) {
            Stacks.Which which = args.item().get().in(her.inventory);
            Stacks.Pick pick = Stacks.pick(her.inventory, which).orElseThrow(
                () -> new ApiError(ErrorKind.NOT_FOUND, "you do not carry " + McRegistries.itemId(which.item()), null));
            stack = her.inventory.mainInventory[pick.slot()];
        } else {
            stack = her.getHeldItem();
        }
        NBTTagCompound infi = TConstructDescribers.infiTool(stack);
        if (infi == null) {
            String got = Stacks.isEmpty(stack) ? "empty hand" : McRegistries.itemId(stack.getItem());
            throw new ApiError(ErrorKind.BAD_ARGUMENT, got + " is not a Tinkers' Construct tool with InfiTool data", null);
        }
        long max = infi.getInteger("TotalDurability");
        long used = Math.max(0L, max > 0L ? Math.min(infi.getInteger("Damage"), max) : infi.getInteger("Damage"));
        long remaining = Math.max(0L, max - used);
        boolean broken = infi.getBoolean("Broken");
        int reinforced = infi.getInteger("Unbreaking");
        boolean unbreakable = reinforced >= 10;
        int harvestLevel = infi.getInteger("HarvestLevel");
        double miningSpeed = Math.round(infi.getInteger("MiningSpeed")) / 100.0;
        int attack = infi.getInteger("Attack");
        int modifiersLeft = infi.getInteger("Modifiers");

        Map<String, String> materials = new LinkedHashMap<>();
        for (String key : MATERIAL_KEYS) {
            if (!infi.hasKey(key)) {
                continue;
            }
            int matId = infi.getInteger(key);
            ToolMaterial mat = TConstructRegistry.getMaterial(matId);
            String label = mat != null ? mat.localizedName() : ("id:" + matId);
            materials.put(key.toLowerCase(java.util.Locale.ROOT), label);
        }

        List<String> modifiers = new ArrayList<>();
        for (String modKey : MODIFIER_KEYS) {
            if (!infi.hasKey(modKey)) {
                continue;
            }
            byte type = infi.getTag(modKey).getId();
            if (type == 1) {
                if (infi.getBoolean(modKey)) {
                    modifiers.add(modKey);
                }
            } else if (type == 2 || type == 3 || type == 4) {
                long val = infi.getInteger(modKey);
                if (val > 0L) {
                    modifiers.add(modKey + ":" + val);
                }
            } else if (type == 11) {
                int[] arr = infi.getIntArray(modKey);
                if (arr != null && arr.length >= 2) {
                    modifiers.add(modKey + ":" + arr[0] + "/" + arr[1]);
                }
            }
        }

        Optional<String> ammo = Optional.empty();
        if (stack.getItem() instanceof IAmmo iAmmo) {
            int maxAmmo = iAmmo.getMaxAmmo(stack);
            if (maxAmmo > 0) {
                ammo = Optional.of(iAmmo.getAmmoCount(stack) + "/" + maxAmmo);
            }
        }
        long[] flux = TConstructDescribers.readFluxEnergy(stack.getTagCompound(), infi);
        return new ToolDetails(
            McRegistries.itemId(stack.getItem()),
            stripFormatting(stack.getDisplayName()),
            used,
            max,
            remaining,
            broken,
            unbreakable,
            reinforced,
            harvestLevel,
            miningSpeed,
            attack,
            modifiersLeft,
            materials,
            modifiers,
            ammo,
            flux != null ? Optional.of(flux[0]) : Optional.empty(),
            flux != null && flux[1] > 0L ? Optional.of(flux[1]) : Optional.empty());
    }

    private static String stripFormatting(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u00a7' && i + 1 < s.length()) {
                i++;
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }
}
