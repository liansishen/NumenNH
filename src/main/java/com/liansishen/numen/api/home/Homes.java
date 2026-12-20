package com.liansishen.numen.api.home;

import java.nio.file.Path;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.NumenIo;
import com.liansishen.numen.api.NumenPaths;
import com.liansishen.numen.api.platform.ServerLifecycle;
import com.liansishen.numen.api.store.Lanes;
import com.mojang.authlib.GameProfile;

/**
 * 按归属组装的落盘位置（1.7.10 适配版）。
 */
public final class Homes {

    private static final String WORLD_DIR = "numen";
    private static final String COMPANIONS = "companions";
    private static final String PLAYERS = "players";
    private static final String SERVER = "server";
    private static final String CLIENT = "client";

    private final Path world;
    private final Path config;
    private final Lanes lanes;
    private final UUID host;

    public Homes(Path world, Path config, Lanes lanes, UUID host) {
        this.world = world;
        this.config = config;
        this.lanes = lanes;
        this.host = host;
    }

    public boolean isHost(UUID player) {
        return this.host != null && this.host.equals(player);
    }

    public Path world() {
        return this.world;
    }

    public Home companion(UUID companion) {
        return home(this.world.resolve(COMPANIONS).resolve(companion.toString()), "companion/" + companion);
    }

    public Home worldOwner(UUID owner) {
        return home(this.world.resolve(PLAYERS).resolve(owner.toString()), "world-owner/" + owner);
    }

    public Home server() {
        return home(this.config.resolve(SERVER), "server");
    }

    public static Home serverHome() {
        return new Home(NumenPaths.config().resolve(SERVER), NumenIo.lanes().io(SERVER));
    }

    public static Path clientDir() {
        return NumenPaths.config().resolve(CLIENT);
    }

    public void forgetCompanion(UUID companion) {
        this.lanes.forget("companion/" + companion);
    }

    private Home home(Path dir, String lane) {
        return new Home(dir, this.lanes.io(lane));
    }

    private static Homes current;
    private static MinecraftServer currentServer;

    static {
        ServerLifecycle.onStopped(() -> {
            synchronized (Homes.class) {
                current = null;
                currentServer = null;
            }
        });
    }

    public static synchronized Homes of(MinecraftServer server) {
        if (current == null || currentServer != server) {
            Path worldDir = worldDirectory(server);
            UUID hostUuid = resolveHostUuid(server);
            current = new Homes(worldDir.resolve(WORLD_DIR), NumenPaths.config(), NumenIo.lanes(), hostUuid);
            currentServer = server;
        }
        return current;
    }

    public static Path worldDirectory(MinecraftServer server) {
        if (server.worldServers != null && server.worldServers.length > 0) {
            WorldServer overworld = server.worldServers[0];
            if (overworld != null && overworld.getSaveHandler() != null
                && overworld.getSaveHandler().getWorldDirectory() != null) {
                return overworld.getSaveHandler().getWorldDirectory().toPath();
            }
        }
        String folder = server.getFolderName();
        if (server.isDedicatedServer()) {
            return server.getFile(folder).toPath();
        }
        return server.getFile("saves/" + folder).toPath();
    }

    private static UUID resolveHostUuid(MinecraftServer server) {
        if (!server.isSinglePlayer()) {
            return null;
        }
        String ownerName = server.getServerOwner();
        if (ownerName == null || ownerName.isEmpty()) {
            return null;
        }
        if (server.getConfigurationManager() != null) {
            EntityPlayerMP online = server.getConfigurationManager().func_152612_a(ownerName);
            if (online != null) {
                return online.getUniqueID();
            }
        }
        if (server.func_152358_ax() != null) {
            GameProfile cached = server.func_152358_ax().func_152655_a(ownerName);
            if (cached != null) {
                return cached.getId();
            }
        }
        return null;
    }
}
