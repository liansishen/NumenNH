package com.liansishen.numen.api.platform.services;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;

import io.netty.buffer.ByteBuf;

/**
 * 跨加载器网络通道契约（1.7.10 由 Forge {@code SimpleNetworkWrapper} 单信封实现）。
 */
public interface INetworkChannel {

    enum Execution {
        NETWORK,
        MAIN
    }

    <T extends Payload> void registerClientToServer(PayloadType<T> type, StreamCodec<? super ByteBuf, T> codec,
        BiConsumer<T, EntityPlayerMP> handler, Execution execution);

    void sendToServer(Payload payload);

    <T extends Payload> void registerServerToClient(PayloadType<T> type, StreamCodec<? super ByteBuf, T> codec,
        Consumer<T> handler);

    void sendToPlayer(EntityPlayerMP player, Payload payload);

    boolean canSend(EntityPlayerMP player, PayloadType<?> type);

    <T extends Payload> void requireOnClient(PayloadType<T> proof, StreamCodec<? super ByteBuf, T> codec,
        Supplier<IChatComponent> refusal);

    default PacketBuf unusedMarker() {
        return null;
    }
}
