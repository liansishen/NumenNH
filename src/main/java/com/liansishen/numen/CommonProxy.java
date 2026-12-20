package com.liansishen.numen;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerDestroyItemEvent;

import com.liansishen.numen.api.CommonClass;
import com.liansishen.numen.api.compat.EquipSlot;
import com.liansishen.numen.api.compat.ServerMainThread;
import com.liansishen.numen.api.entity.CompanionStateWatch;
import com.liansishen.numen.api.entity.Companions;
import com.liansishen.numen.api.entity.FakeClient;
import com.liansishen.numen.api.entity.NumenCommands;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Vigil;
import com.liansishen.numen.api.event.NumenEvents;
import com.liansishen.numen.api.network.ClientPayloadSink;
import com.liansishen.numen.api.network.NumenNetwork;
import com.liansishen.numen.api.network.OwnedBody;
import com.liansishen.numen.api.network.payload.ConsentRequestPayload;
import com.liansishen.numen.api.owner.OwnerPresence;
import com.liansishen.numen.api.permission.Permission;
import com.liansishen.numen.api.platform.PlayerSessions;
import com.liansishen.numen.api.platform.ServerLifecycle;
import com.liansishen.numen.api.platform.forge.ForgePlatformHelper;
import com.liansishen.numen.api.seat.ServerSeats;
import com.liansishen.numen.api.task.CompanionTickDispatcher;
import com.liansishen.numen.api.task.Timers;
import com.liansishen.numen.poc.NumenPocCommand;
import com.liansishen.numen.poc.NumenPocRunner;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartedEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public class CommonProxy {

    public void preInit(FMLPreInitializationEvent event) {
        NumenMod.LOG.info("NumenNH initializing at version {}", Tags.VERSION);
        ForgePlatformHelper.setConfigDir(event.getModConfigurationDirectory().toPath());
        CommonClass.init();

        Permission.installGate();
        NumenEvents.installBodyHooks();
        Vigil.setEngagedProvider(CompanionTickDispatcher::engagedBy);

        OwnerPresence.setSeatOccupiedCheck(ServerSeats::occupied);
        OwnerPresence.setOnOwnerLeftHook(ServerSeats::left);
        ConsentRequestPayload.setClientHandler(p -> ClientPayloadSink.consent.accept(p));
        OwnedBody.setReconcileHook(Companions::reconcileCompanion);
        CompanionTickDispatcher.setReconcilePendingHook(Companions::reconcilePending);
        CompanionTickDispatcher.setRespawnClicksHook(Companions::answerRespawnClicks);
        CompanionTickDispatcher.setStateWatchHook(CompanionStateWatch::tick);
        CompanionTickDispatcher.setWokeUpHook(Companions::onWoke);
        CompanionTickDispatcher.setTaskReportSink(ServerSeats::task);
        Timers.setSeatedCheck(ServerSeats::occupied);
        Timers.setScheduleSaySink(ServerSeats::hear);
        FakeClient.setWinGameSink(Companions::awaitRespawnClick);
        NumenPlayer.setDeathCallback(Companions::onDeath);

        NumenNetwork.register();
        if (com.liansishen.numen.plugins.minecraft.NumenContent.init()) {
            com.liansishen.numen.plugins.minecraft.NumenContent.registerNetwork();
            java.nio.file.Path mcContent = com.liansishen.numen.api.platform.Services.platform()
                .modResource(NumenMod.MODID, "numen_minecraft");
            com.liansishen.numen.api.NumenPlugins.register(
                com.liansishen.numen.plugins.minecraft.Constants.PLUGIN,
                numen -> numen.bundleContent(mcContent));
        }
        com.liansishen.numen.plugins.minecraft.plugins.Builtin.registerAll();
    }

    public void init(FMLInitializationEvent event) {
        FMLCommonHandler.instance().bus().register(new ServerMainThread());
        FMLCommonHandler.instance().bus().register(new SessionListener());
        FMLCommonHandler.instance().bus().register(new CompanionClientTicker());
        FMLCommonHandler.instance().bus().register(new NumenPocRunner());
        MinecraftForge.EVENT_BUS.register(new BodyEventListener());
    }

    public void postInit(FMLPostInitializationEvent event) {}

    public void serverStarting(FMLServerStartingEvent event) {
        ServerLifecycle.fireStarting(event.getServer());
        event.registerServerCommand(new NumenCommands());
        event.registerServerCommand(new NumenPocCommand());
    }

    public void serverStarted(FMLServerStartedEvent event) {
        ServerLifecycle.fireStarted(FMLCommonHandler.instance().getMinecraftServerInstance());
    }

    public void serverStopped(FMLServerStoppedEvent event) {
        ServerLifecycle.fireStopped();
        ServerMainThread.clear();
    }

    public static final class SessionListener {

        @SubscribeEvent
        public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.player instanceof EntityPlayerMP mp) {
                PlayerSessions.joined(mp);
            }
        }

        @SubscribeEvent
        public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
            if (event.player instanceof EntityPlayerMP mp) {
                if (!(mp instanceof NumenPlayer)) {
                    NumenPlayer.OwnerHitTracker.clear(mp.getUniqueID());
                }
                PlayerSessions.left(mp);
            }
        }

        @SubscribeEvent
        public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
            if (event.player instanceof EntityPlayerMP mp) {
                PlayerSessions.changedDimension(mp);
            }
        }
    }

    public static final class CompanionClientTicker {

        @SubscribeEvent
        public void onServerTick(TickEvent.ServerTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            MinecraftServer server = MinecraftServer.getServer();
            if (server == null || server.isServerStopped()) {
                return;
            }
            CompanionTickDispatcher.tick(server);
            if (com.liansishen.numen.plugins.minecraft.NumenContent.isInstalled()) {
                com.liansishen.numen.plugins.minecraft.scan.BlockSearch.tick(server);
                com.liansishen.numen.plugins.minecraft.debug.PathDebugRenderer.serverTick(server);
            }
        }
    }

    public static final class BodyEventListener {

        @SubscribeEvent
        public void onLivingHurt(LivingHurtEvent event) {
            if (event.entityLiving instanceof EntityPlayerMP player && !(player instanceof NumenPlayer)
                && event.source != null && event.source.getEntity() != null && event.entityLiving.worldObj != null) {
                NumenPlayer.OwnerHitTracker.record(
                    player.getUniqueID(),
                    event.source.getEntity(),
                    event.entityLiving.worldObj.getTotalWorldTime());
            }
        }

        @SubscribeEvent
        public void onDestroyItem(PlayerDestroyItemEvent event) {
            if (event.entityPlayer instanceof NumenPlayer np && event.original != null && event.original.getItem() != null) {
                np.recordBrokenGear(event.original.getItem(), EquipSlot.MAINHAND);
            }
        }
    }
}
