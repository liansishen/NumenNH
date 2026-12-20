package com.liansishen.numen.api.entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityBoat;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ItemInWorldManager;
import net.minecraft.server.management.PlayerProfileCache;
import net.minecraft.util.DamageSource;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.CompanionEvent;
import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.EquipSlot;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.platform.ServerLifecycle;
import com.mojang.authlib.GameProfile;

/**
 * 1.7.10 服务端假人身体（完整输入、交互、看护与生命周期钩子）。
 */
public final class NumenPlayer extends EntityPlayerMP {

    private static final String NBT_KEY_OWNER = "NumenOwner";
    private static final int HUNGRY_LEVEL = 6;
    private static final int FED_LEVEL = 14;
    private static final int BROKEN_KEPT = 16;

    /** 主人最近一次被实体攻击的记录，解决 1.7.10 无 {@code getLastDamageSource()} 的问题。 */
    public static final class OwnerHitTracker {

        private record Hit(Entity attacker, long worldTick) {}

        private static final Map<UUID, Hit> LAST_HITS = new ConcurrentHashMap<>();

        static {
            ServerLifecycle.onStopped(LAST_HITS::clear);
        }

        private OwnerHitTracker() {}

        public static void record(UUID playerId, Entity attacker, long worldTick) {
            if (playerId != null && attacker != null) {
                LAST_HITS.put(playerId, new Hit(attacker, worldTick));
            }
        }

        public static void clear(UUID playerId) {
            if (playerId != null) {
                LAST_HITS.remove(playerId);
            }
        }

        static Entity recentAttacker(UUID playerId, long worldTick) {
            Hit hit = LAST_HITS.get(playerId);
            if (hit == null || worldTick - hit.worldTick() > 100L) {
                return null;
            }
            return hit.attacker();
        }
    }

    private static volatile Consumer<NumenPlayer> deathCallback = player -> {};

    private UUID ownerUuid;
    private FakeClient fakeClient = new FakeClient(this);
    private final Controls controls = new Controls();
    private final Look look = new Look(this);
    private final Mouse mouse = new Mouse(this);
    private final BlockWriter writer = new BlockWriter(this);
    private final Hotbar hotbar = new Hotbar(this);
    private final ClientPackets packets = new ClientPackets(this);
    private final Harvest harvest = new Harvest();

    private String deathMessage;
    private String killedBy;
    private String lastDamageName;
    private boolean sleepingLastTick;
    private boolean velocityUnannounced;
    private boolean hungerReported;
    private boolean fullReported;
    private LeftBehind leftBehind;
    private boolean tickFailureLogged;

    private final List<BrokenGear> brokenGear = new ArrayList<>();
    private long brokenGearTotal;

    private final OwnerHurtWatch ownerWatch = new OwnerHurtWatch();
    private final CompanionHurtWatch selfHurtWatch = new CompanionHurtWatch();
    private String hurtAttacker;
    private Entity hurtBy;
    private float hurtAmount;
    private double hurtDistance;
    private String hurtBearing;

    private final Vigil vigil = new Vigil();
    private final Map<Class<?>, Object> bodyState = new HashMap<>();

    public record LeftBehind(ItemStack stack, BlockPos pos) {}

    public record BrokenGear(Item item, EquipSlot slot) {}

    public record OwnerHurt(EntityPlayerMP owner, String attacker, float hp, float maxHp, boolean urgent) {}

    public record CompanionHurt(String attacker, float amount, float hp, float maxHp, double distance,
        String bearing) {}

    public NumenPlayer(MinecraftServer server, WorldServer world, GameProfile profile,
        ItemInWorldManager itemInWorldManager) {
        super(server, world, profile, itemInWorldManager);
        // 1.7.10 EntityPlayerMP 构造方法会把 stepHeight 置为 0.0F，恢复为正常玩家的 0.5F。
        this.stepHeight = 0.5F;
    }

    public static void setDeathCallback(Consumer<NumenPlayer> callback) {
        deathCallback = callback != null ? callback : player -> {};
    }

    public static Vec3d eyePosition(EntityPlayer player) {
        return new Vec3d(player.posX, player.posY + player.getEyeHeight(), player.posZ);
    }

    public static NumenPlayer findByUuid(MinecraftServer server, UUID uuid) {
        if (server == null || uuid == null) {
            return null;
        }
        for (EntityPlayerMP player : server.getConfigurationManager().playerEntityList) {
            if (player instanceof NumenPlayer np && uuid.equals(np.getUniqueID())) {
                return np;
            }
        }
        return null;
    }

    public static String playerName(MinecraftServer server, UUID player) {
        return profileOf(server, player).getName();
    }

    public static GameProfile profileOf(MinecraftServer server, UUID player) {
        if (server == null || player == null) {
            return new GameProfile(player, "");
        }
        for (EntityPlayerMP online : server.getConfigurationManager().playerEntityList) {
            if (player.equals(online.getUniqueID())) {
                return online.getGameProfile();
            }
        }
        PlayerProfileCache cache = server.func_152358_ax();
        if (cache != null) {
            GameProfile cached = cache.func_152652_a(player);
            if (cached != null) {
                return cached;
            }
        }
        return new GameProfile(player, "");
    }

    public UUID getOwnerUuid() {
        return this.ownerUuid;
    }

    public void setOwnerUuid(UUID ownerUuid) {
        this.ownerUuid = ownerUuid;
    }

    public boolean isOwnedByPlayer(UUID playerUuid) {
        return this.ownerUuid != null && this.ownerUuid.equals(playerUuid);
    }

    public EntityPlayerMP resolveOwnerPlayer() {
        if (this.ownerUuid == null || this.mcServer == null) {
            return null;
        }
        for (EntityPlayerMP player : this.mcServer.getConfigurationManager().playerEntityList) {
            if (this.ownerUuid.equals(player.getUniqueID())) {
                return player;
            }
        }
        return null;
    }

    public String ownerName() {
        return this.ownerUuid == null ? "" : playerName(this.mcServer, this.ownerUuid);
    }

    public boolean ensureInInventory(Item item) {
        for (int i = 0; i < this.inventory.getSizeInventory(); i++) {
            ItemStack stack = this.inventory.getStackInSlot(i);
            if (!Stacks.isEmpty(stack) && stack.getItem() == item) {
                return true;
            }
        }
        return false;
    }

    public boolean pollGotHungry() {
        int food = getFoodStats().getFoodLevel();
        if (food >= FED_LEVEL) {
            this.hungerReported = false;
            return false;
        }
        if (food > HUNGRY_LEVEL || this.hungerReported || !isEntityAlive()) {
            return false;
        }
        this.hungerReported = true;
        return true;
    }

    public void touchedItem(EntityItem item) {
        if (this.fullReported || this.leftBehind != null || this.capabilities.isCreativeMode) {
            return;
        }
        ItemStack stack = item.getEntityItem();
        if (Stacks.isEmpty(stack)) {
            return;
        }
        if (hasSpaceFor(this.inventory, stack)) {
            return;
        }
        this.leftBehind = new LeftBehind(stack.copy(), BlockPos.of(item.posX, item.posY, item.posZ));
    }

    private static boolean hasSpaceFor(InventoryPlayer inv, ItemStack stack) {
        if (inv.getFirstEmptyStack() != -1) {
            return true;
        }
        if (!stack.isStackable()) {
            return false;
        }
        for (ItemStack slot : inv.mainInventory) {
            if (!Stacks.isEmpty(slot) && slot.getItem() == stack.getItem()
                && (!slot.getHasSubtypes() || slot.getItemDamage() == stack.getItemDamage())
                && ItemStack.areItemStackTagsEqual(slot, stack)
                && slot.stackSize < Math.min(slot.getMaxStackSize(), inv.getInventoryStackLimit())) {
                return true;
            }
        }
        return false;
    }

    public LeftBehind pollInventoryFull() {
        if (this.leftBehind == null) {
            return null;
        }
        LeftBehind told = this.leftBehind;
        this.leftBehind = null;
        this.fullReported = true;
        return told;
    }

    private void rearmInventoryFull() {
        if (this.inventory.getFirstEmptyStack() != -1) {
            this.fullReported = false;
            this.leftBehind = null;
        }
    }

    public void recordBrokenGear(Item item, EquipSlot slot) {
        if (item == null || slot == null) {
            return;
        }
        if (this.brokenGear.size() == BROKEN_KEPT) {
            this.brokenGear.remove(0);
        }
        this.brokenGear.add(new BrokenGear(item, slot));
        this.brokenGearTotal++;
    }

    public long brokenGearMark() {
        return this.brokenGearTotal;
    }

    public List<BrokenGear> brokenGearSince(long mark) {
        int fresh = (int) Math.min(Math.max(0L, this.brokenGearTotal - mark), this.brokenGear.size());
        return List.copyOf(this.brokenGear.subList(this.brokenGear.size() - fresh, this.brokenGear.size()));
    }

    public OwnerHurt pollOwnerHurt(long now) {
        EntityPlayerMP owner = resolveOwnerPlayer();
        if (owner == null) {
            this.ownerWatch.reset();
            return null;
        }
        Entity attacker = OwnerHitTracker.recentAttacker(owner.getUniqueID(), owner.worldObj.getTotalWorldTime());
        OwnerHurtWatch.Verdict verdict = this.ownerWatch
            .poll(owner.getUniqueID(), owner.getHealth(), attacker != null, now);
        if (verdict == OwnerHurtWatch.Verdict.NONE) {
            return null;
        }
        this.vigil.follow(attacker);
        return new OwnerHurt(
            owner,
            attacker == null ? "unknown" : McRegistries.entityId(attacker),
            owner.getHealth(),
            owner.getMaxHealth(),
            verdict == OwnerHurtWatch.Verdict.DANGER);
    }

    public CompanionHurt pollCompanionHurt(long now, Predicate<Entity> dealtWith) {
        String attacker = this.hurtAttacker;
        boolean dealt = this.hurtBy != null && dealtWith.test(this.hurtBy);
        this.hurtBy = null;
        float amount = this.hurtAmount;
        double distance = this.hurtDistance;
        String bearing = this.hurtBearing;
        this.hurtAttacker = null;
        this.hurtAmount = 0.0f;
        this.hurtDistance = 0.0;
        CompanionHurtWatch.Report report = this.selfHurtWatch
            .poll(attacker, amount, getHealth(), getMaxHealth(), dealt, now);
        return report == null ? null
            : new CompanionHurt(report.attacker(), report.amount(), report.hp(), report.maxHp(), distance, bearing);
    }

    public Vigil vigil() {
        return this.vigil;
    }

    public boolean pollWokeUp() {
        if (!isEntityAlive()) {
            this.sleepingLastTick = false;
            return false;
        }
        boolean now = isPlayerSleeping();
        boolean woke = this.sleepingLastTick && !now;
        this.sleepingLastTick = now;
        return woke;
    }

    public <T> T state(Class<T> type, Supplier<T> init) {
        return type.cast(this.bodyState.computeIfAbsent(type, k -> init.get()));
    }

    @Override
    public void mountEntity(Entity vehicle) {
        super.mountEntity(vehicle);
        if (vehicle instanceof EntityBoat) {
            this.prevRotationYaw = vehicle.rotationYaw;
            this.rotationYaw = vehicle.rotationYaw;
            this.rotationYawHead = vehicle.rotationYaw;
            this.renderYawOffset = vehicle.rotationYaw;
        }
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        boolean took = super.attackEntityFrom(source, amount);
        if (this.velocityChanged) {
            this.velocityChanged = false;
            this.velocityUnannounced = true;
        }
        if (took) {
            this.lastDamageName = source == null ? null
                : source.getEntity() != null ? source.getEntity().getCommandSenderName() : source.getDamageType();
            Entity attacker = source != null ? source.getEntity() : null;
            if (attacker != null) {
                this.hurtAttacker = McRegistries.entityId(attacker);
                this.hurtBy = attacker;
                this.hurtAmount = amount;
                this.hurtDistance = getDistanceToEntity(attacker);
                this.hurtBearing = compass(this, attacker);
                this.vigil.follow(attacker);
            }
            CompanionEvents.fire(CompanionEvent.HURT, new CompanionEvent.Hurt(this, source, amount));
        }
        return took;
    }

    @Override
    public void onDeath(DamageSource cause) {
        this.deathMessage = func_110142_aN().func_151521_b().getUnformattedText();
        this.killedBy = killerOf(cause);
        super.onDeath(cause);
        if (!isEntityAlive()) {
            deathCallback.accept(this);
        }
    }

    private static String killerOf(DamageSource cause) {
        if (cause == null) {
            return "unknown";
        }
        Entity killer = cause.getEntity();
        if (killer != null) {
            return McRegistries.entityId(killer);
        }
        return cause.getDamageType() == null ? "unknown" : cause.getDamageType();
    }

    private static String compass(Entity from, Entity to) {
        double dx = to.posX - from.posX;
        double dz = to.posZ - from.posZ;
        double angle = Math.toDegrees(Math.atan2(dz, dx));
        // Minecraft: +Z=south, -Z=north, +X=east, -X=west
        int idx = (int) Math.round(angle / 45.0) & 7;
        return switch (idx) {
            case 0 -> "east";
            case 1 -> "southeast";
            case 2 -> "south";
            case 3 -> "southwest";
            case 4 -> "west";
            case 5 -> "northwest";
            case 6 -> "north";
            default -> "northeast";
        };
    }

    public String deathMessage() {
        return this.deathMessage;
    }

    public String killedBy() {
        return this.killedBy;
    }

    public String lastDamageName() {
        return this.lastDamageName;
    }

    @com.liansishen.numen.api.Internal
    public FakeClient fakeClient() {
        return this.fakeClient;
    }

    public Controls controls() {
        return this.controls;
    }

    public Look look() {
        return this.look;
    }

    public Mouse mouse() {
        return this.mouse;
    }

    public BlockWriter writer() {
        return this.writer;
    }

    public Harvest harvest() {
        return this.harvest;
    }

    public Hotbar hotbar() {
        return this.hotbar;
    }

    public ClientPackets packets() {
        return this.packets;
    }

    @Override
    public void onUpdate() {
        if (this.isDead || getHealth() <= 0.0F) {
            return;
        }
        if (this.velocityUnannounced) {
            this.velocityUnannounced = false;
            this.velocityChanged = true;
        }
        rearmInventoryFull();
        try {
            super.onUpdate();
        } catch (RuntimeException ex) {
            reportTickFailure("super.onUpdate", ex);
        }
        // 1.7.10 EntityPlayerMP.onUpdate() 不会调用 EntityLivingBase.onUpdate()，
        // 必须由 Physics.step 显式驱动键盘输入、onUpdateEntity、摔落、移动统计与区块追踪。
        try {
            Physics.step(this, this.controls);
        } catch (RuntimeException ex) {
            reportTickFailure("physics step", ex);
        }
    }

    private void reportTickFailure(String phase, RuntimeException ex) {
        if (this.tickFailureLogged) {
            return;
        }
        this.tickFailureLogged = true;
        Constants.LOG.error("[numen] companion {} threw during {}; skipped (logged once)", getUniqueID(), phase, ex);
    }

    @Override
    public void clonePlayer(EntityPlayer oldPlayer, boolean respawnFromEnd) {
        super.clonePlayer(oldPlayer, respawnFromEnd);
        this.stepHeight = 0.5F;
        if (oldPlayer instanceof NumenPlayer prev && prev != this) {
            this.ownerUuid = prev.ownerUuid;
            this.fakeClient = prev.fakeClient.movedTo(this);
        }
        if (this.playerNetServerHandler != null) {
            this.playerNetServerHandler.playerEntity = this;
        }
    }

    @Override
    public void writeEntityToNBT(NBTTagCompound tagCompound) {
        super.writeEntityToNBT(tagCompound);
        if (this.ownerUuid != null) {
            tagCompound.setString(NBT_KEY_OWNER, this.ownerUuid.toString());
        }
    }

    @Override
    public void readEntityFromNBT(NBTTagCompound tagCompound) {
        super.readEntityFromNBT(tagCompound);
        if (tagCompound.hasKey(NBT_KEY_OWNER, 8)) {
            String raw = tagCompound.getString(NBT_KEY_OWNER);
            try {
                this.ownerUuid = UUID.fromString(raw);
            } catch (IllegalArgumentException ignored) {
                this.ownerUuid = null;
            }
        }
    }
}
