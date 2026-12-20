package com.liansishen.numen.api.entity;

import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ItemInWorldManager;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;

import com.liansishen.numen.api.CompanionEvent;
import com.liansishen.numen.api.compat.Vec3d;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;

/**
 * 通过原版服务端登录/断连路径召唤与下线 {@link NumenPlayer}，并负责皮肤注入与 SPAWN/REMOVE 生命周期事件。
 */
public final class CompanionFactory {

    private CompanionFactory() {}

    public static Vec3d findSafeSpawn(WorldServer world, Vec3d center) {
        return SafeSpawn.findNear(world, center);
    }

    public static NumenPlayer spawn(MinecraftServer server, UUID companionUuid, String name, UUID ownerUuid,
        WorldServer world, Vec3d pos) {
        return pos == null
            ? spawn(server, companionUuid, name, ownerUuid, world, null, null, null)
            : spawn(server, companionUuid, name, ownerUuid, world, pos.x(), pos.y(), pos.z());
    }

    public static NumenPlayer spawn(MinecraftServer server, UUID companionUuid, String name, UUID ownerUuid,
        WorldServer world, Double x, Double y, Double z) {
        GameProfile profile = new GameProfile(companionUuid, name);
        try {
            CompanionRegistry.Entry entry = CompanionRegistry.get(server).find(companionUuid);
            if (entry != null && !entry.skinValue().isEmpty()) {
                profile.getProperties().put(
                    "textures",
                    new Property("textures", entry.skinValue(), entry.skinSig().isEmpty() ? null : entry.skinSig()));
            }
        } catch (IllegalStateException ignored) {
            // 无名册的纯 PoC 召唤路径跳过皮肤注入
        }
        ItemInWorldManager itemManager = new ItemInWorldManager(world);
        NumenPlayer player = new NumenPlayer(server, world, profile, itemManager);
        FakeNetworkManager netManager = new FakeNetworkManager();
        FakeNetHandlerPlayServer handler = new FakeNetHandlerPlayServer(server, netManager, player);

        player.setOwnerUuid(ownerUuid);
        server.getConfigurationManager().initializeConnectionToPlayer(netManager, player, handler);
        if (player.getOwnerUuid() == null) {
            player.setOwnerUuid(ownerUuid);
        }
        if (x != null && y != null && z != null) {
            player.playerNetServerHandler.setPlayerLocation(x, y, z, player.rotationYaw, player.rotationPitch);
        }
        player.setGameType(WorldSettings.GameType.SURVIVAL);
        player.fakeClient().arrived();
        CompanionEvents.fire(CompanionEvent.SPAWN, player);
        return player;
    }

    public static void despawn(MinecraftServer server, NumenPlayer player) {
        if (player == null || !server.getConfigurationManager().playerEntityList.contains(player)) {
            return;
        }
        CompanionEvents.fire(CompanionEvent.REMOVE, player);
        player.playerNetServerHandler.onDisconnect(new ChatComponentTranslation("multiplayer.disconnect.quitting"));
    }
}
