package com.liansishen.numen.plugins.minecraft;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.WorldSettings.GameType;

/**
 * 同伴此刻的工作能力画像——1.7.10 唯一翻译点（读自 {@code theItemInWorldManager.getGameType()}）。
 */
public record WorkProfile(
    boolean freeMaterials,
    boolean dropsLoot,
    boolean hasHunger,
    boolean fearless,
    boolean instaBreak) {

    public static final WorkProfile SURVIVAL = new WorkProfile(false, true, true, false, false);
    public static final WorkProfile CREATIVE = new WorkProfile(true, false, false, true, true);

    public static GameType mode(EntityPlayerMP body) {
        return body.theItemInWorldManager.getGameType();
    }

    public static WorkProfile of(EntityPlayerMP body) {
        return mode(body).isCreative() ? CREATIVE : SURVIVAL;
    }
}
