package com.liansishen.numen.api.entity;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.server.MinecraftServer;

/**
 * 假人专属的服务端网络处理器。屏蔽保活与踢出，下行包转交 {@link FakeClient#onOutbound(Packet)}，
 * 保留原版 {@code onDisconnect} 与 {@code setPlayerLocation}。
 */
public final class FakeNetHandlerPlayServer extends NetHandlerPlayServer {

    public FakeNetHandlerPlayServer(MinecraftServer server, NetworkManager networkManager, EntityPlayerMP player) {
        super(server, networkManager, player);
    }

    @Override
    public void onNetworkTick() {
        // 不发送 KeepAlive，也不触发空闲超时踢出。
    }

    @Override
    public void sendPacket(Packet packetIn) {
        if (packetIn != null && this.playerEntity instanceof NumenPlayer np) {
            np.fakeClient().onOutbound(packetIn);
        }
    }

    @Override
    public void kickPlayerFromServer(String reason) {
        // 假人不受反作弊/空闲踢出影响，统一由 CompanionFactory.despawn 管理。
    }
}
