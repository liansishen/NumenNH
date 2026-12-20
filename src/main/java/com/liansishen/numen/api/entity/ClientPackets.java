package com.liansishen.numen.api.entity;

import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.ContainerMerchant;
import net.minecraft.inventory.ContainerRepair;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntitySign;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.ServerMainThread;

/**
 * 1.7.10 假人客户端上行动作的双端安全出口。
 *
 * <p>1.7.10 绝大多数 {@code CxxPacket} 带参构造器标注了 {@code @SideOnly(Side.CLIENT)}，
 * 专用服务端直接 {@code new} 会抛出 {@code NoSuchMethodError}；此处统一直接调用双端安全的原版服务端 API。
 */
public final class ClientPackets {

    private final EntityPlayerMP body;

    public ClientPackets(EntityPlayerMP body) {
        this.body = body;
    }

    public EntityPlayerMP respawn() {
        return this.body.mcServer.getConfigurationManager()
            .respawnPlayer(this.body, this.body.dimension, this.body.playerConqueredTheEnd);
    }

    public void startDestroyBlock(BlockPos pos, Direction face) {
        Direction side = face != null ? face : Direction.UP;
        this.body.theItemInWorldManager.onBlockClicked(pos.x(), pos.y(), pos.z(), side.index());
    }

    public void stopDestroyBlock(BlockPos pos) {
        this.body.theItemInWorldManager.uncheckedTryHarvestBlock(pos.x(), pos.y(), pos.z());
    }

    public void abortDestroyBlock(BlockPos pos) {
        this.body.theItemInWorldManager.cancelDestroyingBlock(pos.x(), pos.y(), pos.z());
    }

    public void setCarriedItem(int slot) {
        if (slot < 0 || slot >= 9) {
            return;
        }
        if (this.body.inventory.currentItem != slot) {
            this.body.inventory.currentItem = slot;
            if (this.body.isUsingItem()) {
                this.body.stopUsingItem();
            }
        }
    }

    public void pickItem(int slot) {
        ItemStack[] main = this.body.inventory.mainInventory;
        if (slot < 0 || slot >= main.length || Stacks.isEmpty(main[slot])) {
            return;
        }
        if (slot < 9) {
            setCarriedItem(slot);
            return;
        }
        int target = pickHotbarSlot(main, this.body.inventory.currentItem);
        ItemStack tmp = main[target];
        main[target] = main[slot];
        main[slot] = tmp;
        setCarriedItem(target);
        this.body.inventoryContainer.detectAndSendChanges();
    }

    private static int pickHotbarSlot(ItemStack[] main, int current) {
        for (int i = 0; i < 9; i++) {
            if (Stacks.isEmpty(main[i])) {
                return i;
            }
        }
        for (int i = 0; i < 9; i++) {
            if (!main[i].isItemEnchanted()) {
                return i;
            }
        }
        return Math.max(0, Math.min(8, current));
    }

    public void flying(boolean flying) {
        this.body.capabilities.isFlying = flying && this.body.capabilities.allowFlying;
        this.body.sendPlayerAbilities();
    }

    public void stopSleeping() {
        if (this.body.isPlayerSleeping()) {
            this.body.wakeUpPlayer(true, true, false);
        }
    }

    public void renameItem(String name) {
        if (this.body.openContainer instanceof ContainerRepair repair) {
            repair.updateItemName(name == null ? "" : name);
        }
    }

    public void selectTrade(int index) {
        if (this.body.openContainer instanceof ContainerMerchant merchant) {
            merchant.setCurrentRecipeIndex(index);
        }
    }

    public void menuButton(int button) {
        if (this.body.openContainer != null) {
            this.body.openContainer.enchantItem(this.body, button);
        }
    }

    public void signUpdate(BlockPos pos, List<String> lines) {
        TileEntity tile = this.body.worldObj.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(tile instanceof TileEntitySign sign) || !sign.func_145914_a()) {
            return;
        }
        if (sign.func_145911_b() != null && sign.func_145911_b() != this.body) {
            return;
        }
        for (int i = 0; i < 4; i++) {
            String line = (lines != null && i < lines.size() && lines.get(i) != null) ? lines.get(i) : "";
            sign.signText[i] = line.length() > 15 ? line.substring(0, 15) : line;
        }
        sign.markDirty();
        this.body.worldObj.markBlockForUpdate(pos.x(), pos.y(), pos.z());
    }

    public void afterHandled(Runnable readBack) {
        ServerMainThread.execute(this.body.mcServer, readBack);
    }
}
