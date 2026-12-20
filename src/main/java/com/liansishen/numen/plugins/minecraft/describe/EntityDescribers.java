package com.liansishen.numen.plugins.minecraft.describe;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.passive.EntityHorse;
import net.minecraft.entity.passive.EntityTameable;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.projectile.EntityFishHook;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.BiomeGenBase;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.NumenPlugins;
import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.describe.Describer;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.gear.GearSlot;
import com.liansishen.numen.api.sdk.Countdown;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.EntityLabel;
import com.liansishen.numen.plugins.minecraft.Constants;
import com.liansishen.numen.plugins.minecraft.WorkProfile;
import com.liansishen.numen.plugins.minecraft.pathing.api.Snapshots;
import com.liansishen.numen.plugins.minecraft.platform.IVanillaAccess;
import com.liansishen.numen.plugins.minecraft.task.chain.HostileResponse;

/**
 * 1.7.10 实体描述回答者集合（无副手、无鞘翅、无 1.14+ 村民等级）。
 */
public final class EntityDescribers {

    private static final String NS = Constants.PLUGIN;
    private static final int MAX_AIR = 300;
    private static final String[] ARMOR_NAMES = { "head", "chest", "legs", "feet" };
    private static final int[] ARMOR_SLOTS = { 4, 3, 2, 1 };
    private static final String[] VILLAGER_PROFESSIONS = {
        "minecraft:farmer", "minecraft:librarian", "minecraft:priest", "minecraft:blacksmith", "minecraft:butcher"
    };

    private EntityDescribers() {}

    public static void install(NumenApi numen) {
        numen.answer(Questions.ENTITY, "health", Describer.of(NS, Health.class, EntityDescribers::health).everyTurn());
        numen.answer(Questions.ENTITY, "hunger", Describer.of(NS, Hunger.class, EntityDescribers::hunger).everyTurn());
        numen.answer(Questions.ENTITY, "effects", Describer.of(NS, Effects.class, EntityDescribers::effects).everyTurn());
        numen.answer(Questions.ENTITY, "water", Describer.of(NS, Water.class, EntityDescribers::water).everyTurn());
        numen.answer(Questions.ENTITY, "riding", Describer.of(NS, Riding.class, EntityDescribers::riding).everyTurn());
        numen.answer(Questions.ENTITY, "gear", Describer.of(NS, Gear.class, EntityDescribers::gear).everyTurn());
        numen.answer(
            Questions.ENTITY,
            "hostile_mobs",
            Describer.of(NS, HostileMobs.class, EntityDescribers::hostileMobs).everyTurn());
        numen.answer(Questions.ENTITY, "movement", Describer.of(NS, Movement.class, EntityDescribers::movement));
        numen.answer(Questions.ENTITY, "location", Describer.of(NS, Location.class, EntityDescribers::location));
        numen.answer(Questions.ENTITY, "experience", Describer.of(NS, Experience.class, EntityDescribers::experience));
        numen.answer(Questions.ENTITY, "attributes", Describer.of(NS, Attributes.class, EntityDescribers::attributes));
        numen.answer(Questions.ENTITY, "respawn", Describer.of(NS, Respawn.class, EntityDescribers::respawn));
        numen.answer(Questions.ENTITY, "player", Describer.of(NS, PlayerFacts.class, EntityDescribers::player));
        numen.answer(Questions.ENTITY, "villager", Describer.of(NS, Villager.class, EntityDescribers::villager));
        numen.answer(Questions.ENTITY, "tame", Describer.of(NS, Tame.class, EntityDescribers::tame));
        numen.answer(Questions.ENTITY, "bobber", Describer.of(NS, Bobber.class, EntityDescribers::bobber));
    }

    public record Health(@Doc("Health, for a living one.") double hp, @Doc("The most health it can have.") double maxHp) {}

    private static Health health(NumenPlayer her, Entity entity) {
        return entity instanceof EntityLivingBase living ? new Health(living.getHealth(), living.getMaxHealth()) : null;
    }

    public record Hunger(@Doc("Food level, 0-20, for a player.") int hunger, double saturation) {}

    private static Hunger hunger(NumenPlayer her, Entity entity) {
        return entity instanceof EntityPlayer player
            ? new Hunger(player.getFoodStats().getFoodLevel(), player.getFoodStats().getSaturationLevel())
            : null;
    }

    public record Effect(
        String id,
        int level,
        @Countdown Optional<Integer> secondsLeft,
        Optional<Boolean> infinite) {}

    public record Effects(List<Effect> effects) {}

    @SuppressWarnings("unchecked")
    private static Effects effects(NumenPlayer her, Entity entity) {
        if (!(entity instanceof EntityLivingBase living)) {
            return null;
        }
        Collection<PotionEffect> active = living.getActivePotionEffects();
        if (active == null || active.isEmpty()) {
            return null;
        }
        List<Effect> out = new ArrayList<>();
        for (PotionEffect effect : active) {
            int pid = effect.getPotionID();
            String name = pid >= 0 && pid < Potion.potionTypes.length && Potion.potionTypes[pid] != null
                ? Potion.potionTypes[pid].getName()
                : "potion:" + pid;
            out.add(new Effect(name, effect.getAmplifier() + 1, Optional.of(effect.getDuration()), Optional.empty()));
        }
        return new Effects(out);
    }

    public record Water(
        boolean inWater,
        Optional<Boolean> headUnderWater,
        Optional<Integer> air,
        Optional<Integer> maxAir) {}

    private static Water water(NumenPlayer her, Entity entity) {
        boolean living = entity instanceof EntityLivingBase;
        int air = entity.getAir();
        boolean shortOfBreath = living && air < MAX_AIR;
        if (!entity.isInWater() && !shortOfBreath) {
            return null;
        }
        return new Water(
            entity.isInWater(),
            living ? Optional.of(entity.isInsideOfMaterial(Material.water)) : Optional.empty(),
            living ? Optional.of(air) : Optional.empty(),
            living ? Optional.of(MAX_AIR) : Optional.empty());
    }

    public record Riding(String riding) {}

    private static Riding riding(NumenPlayer her, Entity entity) {
        return entity.ridingEntity == null ? null : new Riding(EntityLabel.of(entity.ridingEntity));
    }

    public record Held(String item, int count) {}

    public record Hands(Optional<Held> mainhand, Optional<Held> offhand) {}

    public record Gear(Optional<Hands> hands, Optional<Map<String, Object>> worn) {}

    private static Gear gear(NumenPlayer her, Entity entity) {
        if (!(entity instanceof EntityLivingBase living)) {
            return null;
        }
        Optional<Held> main = held(living.getHeldItem());
        Optional<Map<String, Object>> worn = worn(living);
        if (main.isEmpty() && worn.isEmpty()) {
            return null;
        }
        return new Gear(main.isEmpty() ? Optional.empty() : Optional.of(new Hands(main, Optional.empty())), worn);
    }

    private static Optional<Held> held(ItemStack stack) {
        return Stacks.isEmpty(stack) ? Optional.empty()
            : Optional.of(new Held(McRegistries.itemId(stack.getItem()), stack.stackSize));
    }

    private static Optional<Map<String, Object>> worn(EntityLivingBase living) {
        Map<String, List<String>> bySlot = new LinkedHashMap<>();
        if (living instanceof NumenPlayer body) {
            for (GearSlot slot : NumenPlugins.gearSlots(body)) {
                bySlot.computeIfAbsent(slot.name(), k -> new ArrayList<>()).add(itemId(slot.worn()));
            }
        } else {
            boolean any = false;
            for (int i = 0; i < ARMOR_NAMES.length; i++) {
                ItemStack stack = living.getEquipmentInSlot(ARMOR_SLOTS[i]);
                any |= !Stacks.isEmpty(stack);
                bySlot.computeIfAbsent(ARMOR_NAMES[i], k -> new ArrayList<>()).add(itemId(stack));
            }
            if (!any) {
                bySlot.clear();
            }
        }
        if (bySlot.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        bySlot.forEach((name, items) -> out.put(name, items.size() == 1 ? items.get(0) : items));
        return Optional.of(out);
    }

    private static String itemId(ItemStack stack) {
        return Stacks.isEmpty(stack) ? "empty" : McRegistries.itemId(stack.getItem());
    }

    public record HostileMobs(String onHostileMobs) {}

    private static HostileMobs hostileMobs(NumenPlayer her, Entity entity) {
        return entity instanceof NumenPlayer companion ? new HostileMobs(HostileResponse.of(companion).id()) : null;
    }

    public record Movement(boolean onGround, boolean inLava, Optional<Boolean> flying, Optional<Boolean> gliding) {}

    private static Movement movement(NumenPlayer her, Entity entity) {
        return new Movement(
            entity.onGround,
            entity.handleLavaMovement(),
            entity instanceof EntityPlayerMP player ? Optional.of(Snapshots.flying(player)) : Optional.empty(),
            Optional.of(false));
    }

    public record Facing(double yaw, double pitch) {}

    public record Location(Facing facing, String dimension, String biome, List<String> structures) {}

    private static Location location(NumenPlayer her, Entity entity) {
        BlockPos pos = BlockPos.of(entity.posX, entity.posY, entity.posZ);
        String biomeName = "unknown";
        if (entity.worldObj != null) {
            BiomeGenBase biome = entity.worldObj.getBiomeGenForCoords(pos.x(), pos.z());
            if (biome != null && biome.biomeName != null) {
                biomeName = "minecraft:" + biome.biomeName.toLowerCase(Locale.ROOT).replace(' ', '_');
            }
        }
        return new Location(
            new Facing(entity.rotationYaw, entity.rotationPitch),
            McRegistries.dimensionKey(entity.worldObj),
            biomeName,
            List.of());
    }

    public record Levels(int level, int points, double progress) {}

    public record Experience(Levels experience) {}

    private static Experience experience(NumenPlayer her, Entity entity) {
        return entity instanceof EntityPlayer player
            ? new Experience(new Levels(player.experienceLevel, player.experienceTotal, player.experience))
            : null;
    }

    public record Attributes(Map<String, Double> attributes) {}

    private static Attributes attributes(NumenPlayer her, Entity entity) {
        if (!(entity instanceof EntityLivingBase living) || living.getAttributeMap() == null) {
            return null;
        }
        Map<String, Double> out = new TreeMap<>();
        for (Object obj : living.getAttributeMap().getAllAttributes()) {
            if (obj instanceof IAttributeInstance inst && inst.getAttribute() != null) {
                out.put(inst.getAttribute().getAttributeUnlocalizedName(), inst.getAttributeValue());
            }
        }
        return new Attributes(out);
    }

    public record Spawn(BlockPos pos, String dimension, Optional<String> block, Optional<Integer> charges) {}

    public record Respawn(Spawn respawn) {}

    private static Respawn respawn(NumenPlayer her, Entity entity) {
        if (!(entity instanceof EntityPlayerMP player)) {
            return null;
        }
        ChunkCoordinates bed = player.getBedLocation(player.dimension);
        if (bed == null) {
            return null;
        }
        BlockPos pos = new BlockPos(bed.posX, bed.posY, bed.posZ);
        WorldServer level = player.mcServer != null ? player.mcServer.worldServerForDimension(player.dimension) : null;
        Optional<String> block = Optional.empty();
        if (level != null && level.theChunkProviderServer.chunkExists(pos.x() >> 4, pos.z() >> 4)) {
            block = Optional.of(McRegistries.blockId(level.getBlock(pos.x(), pos.y(), pos.z())));
        }
        return new Respawn(new Spawn(pos, McRegistries.dimensionKey(player.dimension), block, Optional.empty()));
    }

    public record Slots(int used, int total) {}

    public record PlayerFacts(String gameMode, Slots backpackSlots) {}

    private static PlayerFacts player(NumenPlayer her, Entity entity) {
        if (!(entity instanceof EntityPlayerMP player)) {
            return null;
        }
        int total = player.inventory.getSizeInventory();
        int used = 0;
        for (int i = 0; i < total; i++) {
            if (!Stacks.isEmpty(player.inventory.getStackInSlot(i))) {
                used++;
            }
        }
        return new PlayerFacts(WorkProfile.mode(player).getName(), new Slots(used, total));
    }

    public record Villager(String profession, int tradeLevel) {}

    private static Villager villager(NumenPlayer her, Entity entity) {
        if (!(entity instanceof EntityVillager v)) {
            return null;
        }
        int p = v.getProfession();
        String name = p >= 0 && p < VILLAGER_PROFESSIONS.length ? VILLAGER_PROFESSIONS[p] : "modded:" + p;
        return new Villager(name, 1);
    }

    public record Tame(boolean tamed, Optional<Boolean> sitting, Optional<Boolean> saddled) {}

    private static Tame tame(NumenPlayer her, Entity entity) {
        if (entity instanceof EntityTameable pet) {
            return new Tame(pet.isTamed(), Optional.of(pet.isSitting()), Optional.empty());
        }
        if (entity instanceof EntityHorse horse) {
            return new Tame(horse.isTame(), Optional.empty(), Optional.of(horse.isHorseSaddled()));
        }
        return null;
    }

    public record Bobber(boolean bite, Optional<String> hooked) {}

    private static Bobber bobber(NumenPlayer her, Entity entity) {
        return entity instanceof EntityFishHook hook
            ? new Bobber(
                IVanillaAccess.INSTANCE.biteCountdown(hook) > 0,
                Optional.ofNullable(hook.field_146043_c).map(EntityLabel::of))
            : null;
    }
}
