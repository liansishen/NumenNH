package com.liansishen.numen.api.owner;

import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.entity.CompanionRegistry;
import com.liansishen.numen.api.program.ServerPrograms;

/**
 * 她的主人在不在——只在这一处判断。
 *
 * <p>节点 1.3A 通过 {@link #setSeatOccupiedCheck(Predicate)} 与 {@link #setOnOwnerLeftHook(Consumer)}
 * 为节点 1.3B 的 {@code ServerSeats} 预留静态钩子；未注入座位前，默认通过 {@link Presence} 与在线玩家列表判定。
 */
public final class OwnerPresence {

    private static volatile Predicate<UUID> seatOccupiedCheck;
    private static volatile Consumer<UUID> onOwnerLeftHook = id -> {};

    private OwnerPresence() {}

    public static void setSeatOccupiedCheck(Predicate<UUID> check) {
        seatOccupiedCheck = check;
    }

    public static void setOnOwnerLeftHook(Consumer<UUID> hook) {
        onOwnerLeftHook = hook != null ? hook : id -> {};
    }

    public static boolean present(UUID companion) {
        Predicate<UUID> check = seatOccupiedCheck;
        if (check != null) {
            return check.test(companion);
        }
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || server.getConfigurationManager() == null) {
            return false;
        }
        CompanionRegistry.Entry entry;
        try {
            entry = CompanionRegistry.get(server).find(companion);
        } catch (IllegalStateException notLoaded) {
            return false;
        }
        if (entry == null || entry.owner() == null) {
            return false;
        }
        for (EntityPlayerMP online : server.getConfigurationManager().playerEntityList) {
            if (entry.owner().equals(online.getUniqueID())) {
                return true;
            }
        }
        return Presence.hasClient(entry.owner());
    }

    public static void playerLeft(MinecraftServer server, UUID person) {
        onOwnerLeftHook.accept(person);
        for (Map.Entry<UUID, CompanionRegistry.Entry> e : CompanionRegistry.get(server).ownedBy(person)) {
            ServerPrograms.ownerGone(e.getKey());
        }
    }
}
