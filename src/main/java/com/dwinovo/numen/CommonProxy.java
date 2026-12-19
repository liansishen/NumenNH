package com.dwinovo.numen;

import java.util.UUID;

import com.dwinovo.numen.api.NumenPaths;
import com.dwinovo.numen.api.compat.ServerMainThread;
import com.dwinovo.numen.api.config.ConfigMigrations;
import com.dwinovo.numen.api.database.WorldDatabase;
import com.dwinovo.numen.api.entity.NumenPlayer;
import com.dwinovo.numen.api.network.NumenNetwork;
import com.dwinovo.numen.api.owner.Presence;
import com.dwinovo.numen.api.platform.ServerLifecycle;
import com.dwinovo.numen.api.platform.forge.ForgePlatformHelper;
import com.dwinovo.numen.poc.NumenPocCommand;
import com.dwinovo.numen.poc.NumenPocRunner;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartedEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;

public class CommonProxy {

    public void preInit(FMLPreInitializationEvent event) {
        NumenMod.LOG.info("Numen GTNH initializing at version {}", Tags.VERSION);
        ForgePlatformHelper.setConfigDir(event.getModConfigurationDirectory().toPath());
        ConfigMigrations.run(NumenPaths.config());
        WorldDatabase.register();
        NumenNetwork.register();
    }

    public void init(FMLInitializationEvent event) {
        FMLCommonHandler.instance().bus().register(new ServerMainThread());
        FMLCommonHandler.instance().bus().register(new SessionListener());
        FMLCommonHandler.instance().bus().register(new NumenPocRunner());
    }

    public void postInit(FMLPostInitializationEvent event) {}

    public void serverStarting(FMLServerStartingEvent event) {
        ServerLifecycle.fireStarting(event.getServer());
        event.registerServerCommand(new NumenPocCommand());
    }

    public void serverStarted(FMLServerStartedEvent event) {
        ServerLifecycle.fireStarted(cpw.mods.fml.common.FMLCommonHandler.instance().getMinecraftServerInstance());
    }

    public void serverStopped(FMLServerStoppedEvent event) {
        ServerLifecycle.fireStopped();
        ServerMainThread.clear();
    }

    public static final class SessionListener {

        @SubscribeEvent
        public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
            if (event.player == null || event.player instanceof NumenPlayer) {
                return;
            }
            UUID playerId = event.player.getUniqueID();
            Presence.left(playerId);
            NumenNetwork.disconnected(playerId);
        }
    }
}
