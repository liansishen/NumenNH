package com.liansishen.numen.api.entity;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;

import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.util.IChatComponent;

import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.concurrent.GenericFutureListener;

/**
 * 无真实客户端连接的内存态 NetworkManager，供 {@link NumenPlayer} 接入
 * {@code ServerConfigurationManager.initializeConnectionToPlayer}。
 */
public final class FakeNetworkManager extends NetworkManager {

    private static final InetSocketAddress LOOPBACK = new InetSocketAddress(InetAddress.getLoopbackAddress(), 0);

    public FakeNetworkManager() {
        super(false);
        // 注册自身为 EmbeddedChannel 的 handler，触发 channelActive 以初始化父类 private channel 字段，
        // 避免 NetworkDispatcher.get(netManager) 访问 manager.channel().attr(...) 时空指针。
        new EmbeddedChannel(this);
    }

    @Override
    public SocketAddress getSocketAddress() {
        return LOOPBACK;
    }

    @Override
    public void scheduleOutboundPacket(Packet inPacket, GenericFutureListener... futureListeners) {
        // 丢弃所有下行包，避免在 outboundPacketsQueue 中无限堆积导致内存泄漏。
    }

    @Override
    public void processReceivedPackets() {
        // 无客户端上行包需要处理。
    }

    @Override
    public void closeChannel(IChatComponent message) {
        // 生命周期由 CompanionFactory 管理，不响应网络层断连。
    }

    @Override
    public void disableAutoRead() {
        // no-op
    }

    @Override
    public boolean isChannelOpen() {
        return true;
    }
}
