package com.liansishen.numen;

import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;

import com.liansishen.numen.api.NumenGateway;
import com.liansishen.numen.api.NumenPaths;
import com.liansishen.numen.api.NumenPlugins;
import com.liansishen.numen.api.client.ClientFiles;
import com.liansishen.numen.api.client.ClientPayloadHandlers;
import com.liansishen.numen.api.client.NumenKeys;
import com.liansishen.numen.api.client.agent.ClientCompanions;
import com.liansishen.numen.api.client.agent.KnownSkins;
import com.liansishen.numen.api.client.agent.NumenRoster;
import com.liansishen.numen.api.client.chat.ChatLines;
import com.liansishen.numen.api.client.chat.QuickVoice;
import com.liansishen.numen.api.client.consent.ConsentCards;
import com.liansishen.numen.api.client.consent.ConsentOutlines;
import com.liansishen.numen.api.client.data.ClientNumenState;
import com.liansishen.numen.api.client.hud.NumenHud;
import com.liansishen.numen.api.client.hud.SpeechBubbleRenderer;
import com.liansishen.numen.api.client.hud.SpeechBubbles;
import com.liansishen.numen.api.client.screen.CrosshairCover;
import com.liansishen.numen.api.client.screen.UiTheme;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.compat.client.GuiGraphics;
import com.liansishen.numen.api.home.Homes;
import com.liansishen.numen.api.network.NumenNetwork;
import com.liansishen.numen.api.platform.forge.ForgeNetworkChannel;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;

/**
 * 1.7.10 客户端代理：所有 {@code net.minecraft.client.*} 引用均隔离于此及 {@code api.client.*} 内。
 */
public class ClientProxy extends CommonProxy {

    @Override
    public void preInit(FMLPreInitializationEvent event) {
        super.preInit(event);
        com.liansishen.numen.plugins.minecraft.debug.client.PathDebugState.install();
        ForgeNetworkChannel.setClientExecutor(ClientMc::execute);
        ClientPayloadHandlers.install();
        ClientFiles.migrate(NumenPaths.config(), Homes.clientDir());
        NumenPlugins.bindClient(NumenGateway::emit);
        UiTheme.init(Homes.clientDir());
    }

    @Override
    public void init(FMLInitializationEvent event) {
        super.init(event);
        NumenKeys.register();
        FMLCommonHandler.instance().bus().register(new ClientFmlEvents());
        MinecraftForge.EVENT_BUS.register(new ClientForgeEvents());
        boolean docshots = Boolean.getBoolean("numen.client.docshots");
        if (docshots) {
            com.liansishen.numen.poc.client.DocShotRunner runner =
                new com.liansishen.numen.poc.client.DocShotRunner();
            FMLCommonHandler.instance().bus().register(runner);
            MinecraftForge.EVENT_BUS.register(runner);
        } else {
            boolean autocheck = Boolean.getBoolean("numen.client.autocheck");
            boolean autojoin = Boolean.getBoolean("numen.client.autojoin");
            if (autocheck || autojoin) {
                com.liansishen.numen.poc.client.ClientPocRunner runner =
                    new com.liansishen.numen.poc.client.ClientPocRunner(!autocheck && autojoin);
                FMLCommonHandler.instance().bus().register(runner);
                MinecraftForge.EVENT_BUS.register(runner);
            }
        }
    }

    public static final class ClientFmlEvents {

        @SubscribeEvent
        public void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            NumenKeys.tick();
            ClientCompanions.tick();
        }

        @SubscribeEvent
        public void onClientDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
            // Netty IO 线程触发，切回主线程清理客户端单例状态
            ClientMc.execute(() -> {
                ClientCompanions.disconnected();
                NumenNetwork.disconnectedFromServer();
                ClientNumenState.clear();
                KnownSkins.clear();
                SpeechBubbles.clear();
                QuickVoice.clear();
                ChatLines.clearLive();
                NumenRoster.instance().clear();
                ConsentCards.clear();
                com.liansishen.numen.plugins.minecraft.debug.client.PathDebugState.clear();
            });
        }
    }

    public static final class ClientForgeEvents {

        @SubscribeEvent
        public void onRenderOverlayPre(RenderGameOverlayEvent.Pre event) {
            if (event.type == RenderGameOverlayEvent.ElementType.CROSSHAIRS) {
                Minecraft mc = ClientMc.mc();
                if (mc != null && mc.currentScreen instanceof CrosshairCover cover && cover.crosshairAlpha() <= 0.05f) {
                    event.setCanceled(true);
                }
            }
        }

        @SubscribeEvent
        public void onRenderOverlayPost(RenderGameOverlayEvent.Post event) {
            if (event.type == RenderGameOverlayEvent.ElementType.ALL) {
                NumenHud.render(new GuiGraphics());
            }
        }

        @SubscribeEvent
        public void onRenderWorldLast(RenderWorldLastEvent event) {
            ConsentOutlines.render(event.partialTicks);
            SpeechBubbleRenderer.renderAll(event.partialTicks);
            com.liansishen.numen.plugins.minecraft.debug.client.PathDebugRenderer.render(event.partialTicks);
        }
    }
}
