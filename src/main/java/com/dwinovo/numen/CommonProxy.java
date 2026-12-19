package com.dwinovo.numen;

import com.dwinovo.numen.poc.NumenPocCommand;
import com.dwinovo.numen.poc.NumenPocRunner;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;

public class CommonProxy {

    public void preInit(FMLPreInitializationEvent event) {
        NumenMod.LOG.info("Numen GTNH initializing at version {}", Tags.VERSION);
    }

    public void init(FMLInitializationEvent event) {
        FMLCommonHandler.instance().bus().register(new NumenPocRunner());
    }

    public void postInit(FMLPostInitializationEvent event) {}

    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new NumenPocCommand());
    }
}
