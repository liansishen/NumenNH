package com.dwinovo.numen.api.entity;

import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ItemInWorldManager;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;

import com.dwinovo.numen.api.compat.Vec3d;
import com.mojang.authlib.GameProfile;

/**
 * 通过原版服务端登录/断连路径召唤与下线 {@link NumenPlayer}。
 */
public final class CompanionFactory {

    private CompanionFactory() {}

    public static Vec3d findSafeSpawn(WorldServer world, Vec3d center) {
        return SafeSpawn.findNear(world, center);
    }

    public static NumenPlayer spawn(MinecraftServer server, UUID companionUuid, String name, UUID ownerUuid,
        WorldServer world, Double x, Double y, Double z) {
        GameProfile profile = new GameProfile(companionUuid, name);
        ItemInWorldManager itemManager = new ItemInWorldManager(world);
        NumenPlayer player = new NumenPlayer(server, world, profile, itemManager);
        FakeNetworkManager netManager = new FakeNetworkManager();
        FakeNetHandlerPlayServer handler = new FakeNetHandlerPlayServer(server, netManager, player);

        player.setOwnerUuid(ownerUuid);
        server.getConfigurationManager().initializeConnectionToPlayer(netManager, player, handler);
        if (player.getOwnerUuid() == null) {
            player.setOwnerUuid(ownerUuid);
        }
        // 显式坐标在 initializeConnectionToPlayer 之后设置，确保胜过 .dat 或随机出生点。
        if (x != null && y != null && z != null) {
            player.playerNetServerHandler.setPlayerLocation(x, y, z, player.rotationYaw, player.rotationPitch);
        }
        player.setGameType(WorldSettings.GameType.SURVIVAL);
        player.fakeClient().arrived();
        return player;
    }

    public static void despawn(MinecraftServer server, NumenPlayer player) {
        if (player == null || !server.getConfigurationManager().playerEntityList.contains(player)) {
            return;
        }
        player.playerNetServerHandler.onDisconnect(new ChatComponentTranslation("multiplayer.disconnect.quitting"));
    }
}
