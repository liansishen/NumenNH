package com.liansishen.numen.api.config;

import net.minecraft.command.ICommandSender;

import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.platform.Services;

/**
 * 谁能改服务器上的配置（单人房主或 op 4 级），以及同伴执行命令时的权限等级（只取主人，不取她自己）。
 */
public final class Authority {

    private Authority() {}

    public static boolean isAdmin(ICommandSender sender) {
        return Services.permissions().isAdmin(sender);
    }

    public static int commandLevel(NumenPlayer her) {
        return Services.permissions().commandLevel(her.mcServer, her.getOwnerUuid());
    }
}
