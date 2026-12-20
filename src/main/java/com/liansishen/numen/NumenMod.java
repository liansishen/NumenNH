package com.liansishen.numen;

import java.util.Map;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartedEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.network.NetworkCheckHandler;
import cpw.mods.fml.relauncher.Side;

@Mod(
    modid = NumenMod.MODID,
    version = Tags.VERSION,
    name = NumenMod.MODNAME,
    acceptedMinecraftVersions = "[1.7.10]")
public class NumenMod {

    public static final String MODID = "numennh";
    public static final String MODNAME = "NumenNH";
    public static final Logger LOG = LogManager.getLogger(MODID);

    @SidedProxy(clientSide = "com.liansishen.numen.ClientProxy", serverSide = "com.liansishen.numen.CommonProxy")
    public static CommonProxy proxy;

    /**
     * 单向必装握手检查：{@code side} 表示远端侧。
     * {@code Side.SERVER} 表示客户端连接纯原版/无 Numen 服务端，允许放行；
     * {@code Side.CLIENT} 表示服务端校验客户端，要求客户端必须安装 {@code numennh}。
     */
    @NetworkCheckHandler
    public boolean checkModLists(Map<String, String> remoteMods, Side side) {
        if (side == Side.SERVER) {
            return true;
        }
        return remoteMods.containsKey(MODID);
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        proxy.preInit(event);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        proxy.init(event);
    }

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        proxy.postInit(event);
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        proxy.serverStarting(event);
    }

    @Mod.EventHandler
    public void serverStarted(FMLServerStartedEvent event) {
        proxy.serverStarted(event);
    }

    @Mod.EventHandler
    public void serverStopped(FMLServerStoppedEvent event) {
        proxy.serverStopped(event);
    }
}
