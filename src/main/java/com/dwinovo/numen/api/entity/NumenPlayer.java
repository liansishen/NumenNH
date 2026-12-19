package com.dwinovo.numen.api.entity;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ItemInWorldManager;
import net.minecraft.world.WorldServer;

import com.dwinovo.numen.NumenMod;
import com.mojang.authlib.GameProfile;

/**
 * 服务端假人身体（PoC 最小闭环，对齐阶段 1 包结构）。
 */
public final class NumenPlayer extends EntityPlayerMP {

    private static final String NBT_KEY_OWNER = "NumenOwner";

    private UUID ownerUuid;
    private float controlledForward;
    private float controlledStrafe;
    private boolean controlledJump;
    private boolean tickFailureLogged;

    public NumenPlayer(MinecraftServer server, WorldServer world, GameProfile profile,
        ItemInWorldManager itemInWorldManager) {
        super(server, world, profile, itemInWorldManager);
        // 1.7.10 EntityPlayerMP 构造方法会把 stepHeight 置为 0.0F，此处恢复为正常玩家的 0.5F。
        this.stepHeight = 0.5F;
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

    public void setControlledMove(float forward, float strafe, boolean jump) {
        this.controlledForward = forward;
        this.controlledStrafe = strafe;
        this.controlledJump = jump;
    }

    public void clearControls() {
        this.controlledForward = 0.0F;
        this.controlledStrafe = 0.0F;
        this.controlledJump = false;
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

    @Override
    public void onUpdate() {
        if (this.isDead || this.getHealth() <= 0.0F) {
            return;
        }
        try {
            super.onUpdate();
        } catch (RuntimeException ex) {
            reportTickFailure("super.onUpdate", ex);
        }
        // 1.7.10 EntityPlayerMP.onUpdate() 不会调用 EntityLivingBase.onUpdate()，
        // 必须显式执行 onUpdateEntity() 才能驱动移动物理与状态更新。
        try {
            this.moveForward = this.controlledForward;
            this.moveStrafing = this.controlledStrafe;
            this.isJumping = this.controlledJump;
            double prevY = this.posY;
            this.onUpdateEntity();
            this.handleFalling(this.posY - prevY, this.onGround);
            this.mcServer.getConfigurationManager().updatePlayerPertinentChunks(this);
        } catch (RuntimeException ex) {
            reportTickFailure("physics step", ex);
        }
    }

    private void reportTickFailure(String phase, RuntimeException ex) {
        if (this.tickFailureLogged) {
            return;
        }
        this.tickFailureLogged = true;
        NumenMod.LOG.error("[numen] companion {} threw during {}; skipped (logged once)", getUniqueID(), phase, ex);
    }

    @Override
    public void clonePlayer(EntityPlayer oldPlayer, boolean respawnFromEnd) {
        super.clonePlayer(oldPlayer, respawnFromEnd);
        if (oldPlayer instanceof NumenPlayer prev && prev != this) {
            this.ownerUuid = prev.ownerUuid;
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
