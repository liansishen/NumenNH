package com.liansishen.numen.plugins.minecraft.describe;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.describe.Describer;
import com.liansishen.numen.api.describe.ItemDurability;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.plugins.minecraft.Constants;

/**
 * 1.7.10 物品属性描述回答者（基于 {@link NBTTagCompound}、{@link EnchantmentHelper}、{@link ItemPotion}）。
 */
public final class ItemDescribers {

    private static final String NS = Constants.PLUGIN;

    private ItemDescribers() {}

    public static void install(NumenApi numen) {
        numen.answer(Questions.ITEM, "display", Describer.of(NS, Display.class, ItemDescribers::display));
        numen.answer(Questions.ITEM, "enchantments", Describer.of(NS, Enchanted.class, ItemDescribers::enchantments));
        numen.answer(
            Questions.ITEM,
            "stored_enchantments",
            Describer.of(NS, StoredEnchanted.class, ItemDescribers::storedEnchantments));
        numen.answer(Questions.ITEM, "potion", Describer.of(NS, PotionInfo.class, ItemDescribers::potion));
        numen.answer(Questions.ITEM, "head", Describer.of(NS, Head.class, ItemDescribers::head));
        numen.answer(Questions.ITEM, "durability", Describer.of(NS, Durability.class, ItemDescribers::durability));
    }

    public record Display(
        @Doc("The name it was given.") Optional<String> customName,
        @Doc("The lines of description written on it.") Optional<List<String>> lore) {}

    static Display display(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack) || !stack.hasTagCompound() || !stack.getTagCompound().hasKey("display", 10)) {
            return null;
        }
        NBTTagCompound disp = stack.getTagCompound().getCompoundTag("display");
        Optional<String> name = disp.hasKey("Name", 8) ? Optional.of(disp.getString("Name")) : Optional.empty();
        Optional<List<String>> lore = Optional.empty();
        if (disp.hasKey("Lore", 9)) {
            NBTTagList list = disp.getTagList("Lore", 8);
            if (list.tagCount() > 0) {
                List<String> lines = new ArrayList<>(list.tagCount());
                for (int i = 0; i < list.tagCount(); i++) {
                    lines.add(list.getStringTagAt(i));
                }
                lore = Optional.of(lines);
            }
        }
        return name.isEmpty() && lore.isEmpty() ? null : new Display(name, lore);
    }

    public record Enchanted(Map<String, Integer> enchantments) {}

    public record StoredEnchanted(Map<String, Integer> storedEnchantments) {}

    @SuppressWarnings("unchecked")
    static Enchanted enchantments(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack) || !stack.isItemEnchanted()) {
            return null;
        }
        Map<Integer, Integer> map = EnchantmentHelper.getEnchantments(stack);
        Map<String, Integer> out = formatEnchants(map);
        return out == null ? null : new Enchanted(out);
    }

    static StoredEnchanted storedEnchantments(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack) || !stack.hasTagCompound() || !stack.getTagCompound().hasKey("StoredEnchantments", 9)) {
            return null;
        }
        NBTTagList list = stack.getTagCompound().getTagList("StoredEnchantments", 10);
        Map<String, Integer> out = new TreeMap<>();
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound entry = list.getCompoundTagAt(i);
            int id = entry.getShort("id");
            int lvl = entry.getShort("lvl");
            out.put(enchantName(id), lvl);
        }
        return out.isEmpty() ? null : new StoredEnchanted(out);
    }

    private static Map<String, Integer> formatEnchants(Map<Integer, Integer> raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        Map<String, Integer> out = new TreeMap<>();
        for (Map.Entry<Integer, Integer> e : raw.entrySet()) {
            out.put(enchantName(e.getKey()), e.getValue());
        }
        return out.isEmpty() ? null : out;
    }

    private static String enchantName(int id) {
        if (id >= 0 && id < Enchantment.enchantmentsList.length && Enchantment.enchantmentsList[id] != null) {
            return Enchantment.enchantmentsList[id].getName();
        }
        return "enchant:" + id;
    }

    public record PotionInfo(Optional<String> potion, Optional<List<String>> potionEffects) {}

    @SuppressWarnings("unchecked")
    static PotionInfo potion(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack) || !(stack.getItem() instanceof ItemPotion itemPotion)) {
            return null;
        }
        List<PotionEffect> effects = itemPotion.getEffects(stack);
        if (effects == null || effects.isEmpty()) {
            return null;
        }
        List<String> names = new ArrayList<>(effects.size());
        for (PotionEffect eff : effects) {
            int pid = eff.getPotionID();
            names.add(pid >= 0 && pid < Potion.potionTypes.length && Potion.potionTypes[pid] != null
                ? Potion.potionTypes[pid].getName()
                : "potion:" + pid);
        }
        return new PotionInfo(Optional.of("meta:" + stack.getItemDamage()), Optional.of(names));
    }

    public record Head(Optional<String> headOwner, Optional<String> headUuid) {}

    static Head head(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack) || !stack.hasTagCompound() || !stack.getTagCompound().hasKey("SkullOwner")) {
            return null;
        }
        NBTTagCompound tag = stack.getTagCompound();
        if (tag.hasKey("SkullOwner", 8)) {
            return new Head(Optional.of(tag.getString("SkullOwner")), Optional.empty());
        }
        if (tag.hasKey("SkullOwner", 10)) {
            NBTTagCompound owner = tag.getCompoundTag("SkullOwner");
            Optional<String> name = owner.hasKey("Name", 8) ? Optional.of(owner.getString("Name")) : Optional.empty();
            Optional<String> id = owner.hasKey("Id", 8) ? Optional.of(owner.getString("Id")) : Optional.empty();
            return name.isEmpty() && id.isEmpty() ? null : new Head(name, id);
        }
        return null;
    }

    public record Durability(
        @Doc("Durability used so far.") long durabilityUsed,
        @Doc("Total durability of this item.") long durabilityMax,
        @Doc("Durability remaining before breaking.") long durabilityRemaining,
        @Doc("True when a modded tool is broken and must be repaired before use.") Optional<Boolean> broken) {}

    static Durability durability(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return null;
        }
        ItemDurability.Reading custom = ItemDurability.readOf(stack);
        if (custom != null) {
            return new Durability(
                custom.used(),
                custom.max(),
                custom.remaining(),
                custom.broken() ? Optional.of(true) : Optional.empty());
        }
        if (!stack.isItemDamaged()) {
            return null;
        }
        long used = stack.getItemDamage();
        long max = stack.getMaxDamage();
        return new Durability(used, max, Math.max(0L, max - used), Optional.empty());
    }
}
