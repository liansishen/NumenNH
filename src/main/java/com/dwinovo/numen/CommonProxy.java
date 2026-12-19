package com.dwinovo.numen;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerDestroyItemEvent;

import com.dwinovo.numen.api.CompanionEvent;
import com.dwinovo.numen.api.NumenPaths;
import com.dwinovo.numen.api.NumenPlugins;
import com.dwinovo.numen.api.compat.EquipSlot;
import com.dwinovo.numen.api.compat.ServerMainThread;
import com.dwinovo.numen.api.config.ConfigMigrations;
import com.dwinovo.numen.api.database.WorldDatabase;
import com.dwinovo.numen.api.entity.CompanionRegistry;
import com.dwinovo.numen.api.entity.CompanionStateWatch;
import com.dwinovo.numen.api.entity.Companions;
import com.dwinovo.numen.api.entity.FakeClient;
import com.dwinovo.numen.api.entity.NumenCommands;
import com.dwinovo.numen.api.entity.NumenPlayer;
import com.dwinovo.numen.api.entity.Vigil;
import com.dwinovo.numen.api.event.NumenEvents;
import com.dwinovo.numen.api.network.ClientPayloadSink;
import com.dwinovo.numen.api.network.NumenNetwork;
import com.dwinovo.numen.api.network.OwnedBody;
import com.dwinovo.numen.api.network.payload.ConsentRequestPayload;
import com.dwinovo.numen.api.owner.OwnerPresence;
import com.dwinovo.numen.api.permission.Permission;
import com.dwinovo.numen.api.permission.PermissionApi;
import com.dwinovo.numen.api.permission.PermissionStore;
import com.dwinovo.numen.api.platform.PlayerSessions;
import com.dwinovo.numen.api.platform.ServerLifecycle;
import com.dwinovo.numen.api.platform.forge.ForgePlatformHelper;
import com.dwinovo.numen.api.script.BuiltinModules;
import com.dwinovo.numen.api.seat.ServerSeats;
import com.dwinovo.numen.api.task.CompanionTickDispatcher;
import com.dwinovo.numen.api.task.TaskApi;
import com.dwinovo.numen.api.task.Timers;
import com.dwinovo.numen.api.task.chain.FloatChain;
import com.dwinovo.numen.api.task.chain.SpeakingLookChain;
import com.dwinovo.numen.api.task.reflex.ReflexRegistry;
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
import cpw.mods.fml.common.gameevent.TickEvent;

public class CommonProxy {

    private static volatile boolean hostRegistered;

    public void preInit(FMLPreInitializationEvent event) {
        NumenMod.LOG.info("Numen GTNH initializing at version {}", Tags.VERSION);
        ForgePlatformHelper.setConfigDir(event.getModConfigurationDirectory().toPath());
        ConfigMigrations.run(NumenPaths.config());
        WorldDatabase.register();
        // 严格排在 WorldDatabase.register() 之后，确保先开库再加载名册、权限、定时与座位。
        CompanionRegistry.register();
        PermissionStore.register();
        Timers.register();
        ServerSeats.register();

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
        registerHostOnce();
    }

    private static synchronized void registerHostOnce() {
        if (hostRegistered) {
            return;
        }
        hostRegistered = true;
        NumenPlugins.registerHost(n -> {
            n.api(PermissionApi.class);
            n.api(TaskApi.class);
            n.module("geometry", BuiltinModules.classpath("numen/modules/numen/geometry.lua"));
            n.on(CompanionEvent.DEATH, CompanionTickDispatcher::clearActiveTask);
            n.on(CompanionEvent.REMOVE, CompanionTickDispatcher::onCompanionRemoved);
        });
        ReflexRegistry.register(new SpeakingLookChain());
        ReflexRegistry.register(new FloatChain());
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
