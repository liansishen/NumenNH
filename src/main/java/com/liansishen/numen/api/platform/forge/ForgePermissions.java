package com.liansishen.numen.api.platform.forge;

import java.util.UUID;

import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.UserListOps;
import net.minecraft.server.management.UserListOpsEntry;

import com.liansishen.numen.api.home.Homes;
import com.liansishen.numen.api.platform.services.IPermissions;
import com.mojang.authlib.GameProfile;

/**
 * 1.7.10 权限查询实现（单人房主视为 4 级管理员，控制台/RCON 视为拥有管理权限）。
 */
public final class ForgePermissions implements IPermissions {

    @Override
    public boolean isAdmin(ICommandSender source) {
        if (source == null) {
            return false;
        }
        if (!(source instanceof EntityPlayerMP player)) {
            return true;
        }
        return commandLevel(player.mcServer, player.getUniqueID()) >= 4;
    }

    @Override
    public boolean isGameMaster(ICommandSender source) {
        if (source == null) {
            return false;
        }
        if (!(source instanceof EntityPlayerMP player)) {
            return true;
        }
        return commandLevel(player.mcServer, player.getUniqueID()) >= 2;
    }

    @Override
    public int commandLevel(MinecraftServer server, UUID owner) {
        if (server == null || owner == null) {
            return 0;
        }
        if (Homes.of(server).isHost(owner)) {
            return 4;
        }
        if (server.getConfigurationManager() == null) {
            return 0;
        }
        UserListOps ops = server.getConfigurationManager().func_152603_m();
        if (ops == null) {
            return 0;
        }
        GameProfile profile = resolveProfile(server, owner);
        UserListOpsEntry entry = (UserListOpsEntry) ops.func_152683_b(profile);
        return entry == null ? 0 : entry.func_152644_a();
    }

    private static GameProfile resolveProfile(MinecraftServer server, UUID uuid) {
        if (server.getConfigurationManager() != null) {
            for (EntityPlayerMP p : server.getConfigurationManager().playerEntityList) {
                if (uuid.equals(p.getUniqueID())) {
                    return p.getGameProfile();
                }
            }
        }
        if (server.func_152358_ax() != null) {
            GameProfile cached = server.func_152358_ax().func_152652_a(uuid);
            if (cached != null) {
                return cached;
            }
        }
        return new GameProfile(uuid, "");
    }
}
