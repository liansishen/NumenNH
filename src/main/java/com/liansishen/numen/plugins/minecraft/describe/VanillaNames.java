package com.liansishen.numen.plugins.minecraft.describe;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.player.EntityPlayer;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.Questions;

/**
 * 1.7.10 实体名字回答者：玩家名与命名牌自定义名。
 */
public final class VanillaNames {

    private VanillaNames() {}

    public static void install(NumenApi numen) {
        numen.answer(Questions.ENTITY_NAME, "player", VanillaNames::player);
        numen.answer(Questions.ENTITY_NAME, "name_tag", VanillaNames::nameTag);
    }

    static String player(Entity entity) {
        return entity instanceof EntityPlayer player ? player.getGameProfile().getName() : null;
    }

    static String nameTag(Entity entity) {
        if (entity instanceof EntityLiving living && living.hasCustomNameTag()) {
            return living.getCustomNameTag();
        }
        return null;
    }
}
