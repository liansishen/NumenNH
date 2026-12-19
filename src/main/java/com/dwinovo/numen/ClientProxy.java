package com.dwinovo.numen;

import net.minecraft.client.Minecraft;

import com.dwinovo.numen.api.platform.forge.ForgeNetworkChannel;

import cpw.mods.fml.common.event.FMLPreInitializationEvent;

public class ClientProxy extends CommonProxy {

    @Override
    public void preInit(FMLPreInitializationEvent event) {
        super.preInit(event);
        // 仅在客户端侧注入 Minecraft 主线程调度器，防止专用服务端加载 client 类。
        ForgeNetworkChannel.setClientExecutor(task -> Minecraft.getMinecraft().func_152344_a(task));
    }
}
