package com.liansishen.numen.api.platform.forge;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.ServerMainThread;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.platform.services.INetworkChannel;

import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/**
 * 基于 Forge {@link SimpleNetworkWrapper} 的单信封网络通道实现。
 * 注意：严禁在此类直接引用 {@code net.minecraft.client.*}，客户端调度器由 {@code ClientProxy} 注入。
 */
public final class ForgeNetworkChannel implements INetworkChannel {

    private static final int MAX_TYPE_ID_CHARS = 256;
    private static final int MAX_ENVELOPE_BYTES = 32_760;

    private record ServerRoute(StreamCodec<? super ByteBuf, Payload> codec,
        BiConsumer<Payload, EntityPlayerMP> handler, Execution execution) {}

    private record ClientRoute(StreamCodec<? super ByteBuf, Payload> codec, Consumer<Payload> handler) {}

    private static final Map<String, ServerRoute> C2S_ROUTES = new ConcurrentHashMap<>();
    private static final Map<String, ClientRoute> S2C_ROUTES = new ConcurrentHashMap<>();

    private static volatile SimpleNetworkWrapper channel;
    private static volatile Consumer<Runnable> clientExecutor = Runnable::run;

    public static void setClientExecutor(Consumer<Runnable> executor) {
        if (executor != null) {
            clientExecutor = executor;
        }
    }

    private static SimpleNetworkWrapper ensureChannel() {
        SimpleNetworkWrapper existing = channel;
        if (existing != null) {
            return existing;
        }
        synchronized (ForgeNetworkChannel.class) {
            if (channel == null) {
                SimpleNetworkWrapper created = NetworkRegistry.INSTANCE.newSimpleChannel(Constants.MOD_ID);
                created.registerMessage(ServerEnvelopeHandler.class, NumenEnvelopeMessage.class, 0, Side.SERVER);
                created.registerMessage(ClientEnvelopeHandler.class, NumenEnvelopeMessage.class, 1, Side.CLIENT);
                channel = created;
            }
            return channel;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T unchecked(Object value) {
        return (T) value;
    }

    @Override
    public <T extends Payload> void registerClientToServer(PayloadType<T> type, StreamCodec<? super ByteBuf, T> codec,
        BiConsumer<T, EntityPlayerMP> handler, Execution execution) {
        ensureChannel();
        C2S_ROUTES.put(type.id().toString(), new ServerRoute(unchecked(codec), unchecked(handler), execution));
    }

    @Override
    public void sendToServer(Payload payload) {
        ServerRoute route = C2S_ROUTES.get(payload.type().id().toString());
        if (route == null) {
            throw new IllegalArgumentException("C2S payload not registered: " + payload.type().id());
        }
        ensureChannel().sendToServer(encode(payload.type().id(), route.codec(), payload));
    }

    @Override
    public <T extends Payload> void registerServerToClient(PayloadType<T> type, StreamCodec<? super ByteBuf, T> codec,
        Consumer<T> handler) {
        ensureChannel();
        S2C_ROUTES.put(type.id().toString(), new ClientRoute(unchecked(codec), unchecked(handler)));
    }

    @Override
    public void sendToPlayer(EntityPlayerMP player, Payload payload) {
        ClientRoute route = S2C_ROUTES.get(payload.type().id().toString());
        if (route == null) {
            throw new IllegalArgumentException("S2C payload not registered: " + payload.type().id());
        }
        ensureChannel().sendTo(encode(payload.type().id(), route.codec(), payload), player);
    }

    @Override
    public boolean canSend(EntityPlayerMP player, PayloadType<?> type) {
        if (player == null || player instanceof NumenPlayer || player.playerNetServerHandler == null
            || player.mcServer == null || player.mcServer.getConfigurationManager() == null) {
            return false;
        }
        return player.mcServer.getConfigurationManager().playerEntityList.contains(player);
    }

    @Override
    public <T extends Payload> void requireOnClient(PayloadType<T> proof, StreamCodec<? super ByteBuf, T> codec,
        Supplier<IChatComponent> refusal) {
        // 1.7.10 的单向必装强制校验已在 NumenMod.@NetworkCheckHandler 中完成。
        Constants.LOG.debug("[numen-net] client requirement enforced via @NetworkCheckHandler (proof={})", proof.id());
    }

    private static NumenEnvelopeMessage encode(ResourceLocation id, StreamCodec<? super ByteBuf, Payload> codec,
        Payload payload) {
        ByteBuf buf = Unpooled.buffer();
        try {
            codec.encode(buf, payload);
            return new NumenEnvelopeMessage(id.toString(), PacketBuf.toByteArray(buf));
        } finally {
            buf.release();
        }
    }

    private static void handleFromClient(NumenEnvelopeMessage message, MessageContext ctx) {
        if (message == null || message.typeId == null || ctx == null || ctx.getServerHandler() == null) {
            return;
        }
        ServerRoute route = C2S_ROUTES.get(message.typeId);
        if (route == null) {
            Constants.LOG.warn("[numen-net] ignored unknown C2S payload: {}", message.typeId);
            return;
        }
        EntityPlayerMP sender = ctx.getServerHandler().playerEntity;
        if (sender == null) {
            return;
        }
        Payload decoded = decode(route.codec(), message.data);
        Constants.LOG.debug("[numen-net] C2S recv {} from {}", message.typeId, sender.getGameProfile().getName());
        if (route.execution() == Execution.MAIN) {
            ServerMainThread.execute(sender.mcServer, () -> route.handler().accept(decoded, sender));
        } else {
            route.handler().accept(decoded, sender);
        }
    }

    private static void handleFromServer(NumenEnvelopeMessage message) {
        if (message == null || message.typeId == null) {
            return;
        }
        ClientRoute route = S2C_ROUTES.get(message.typeId);
        if (route == null) {
            Constants.LOG.warn("[numen-net] ignored unknown S2C payload: {}", message.typeId);
            return;
        }
        Payload decoded = decode(route.codec(), message.data);
        Constants.LOG.debug("[numen-net] S2C recv {}", message.typeId);
        clientExecutor.accept(() -> route.handler().accept(decoded));
    }

    private static Payload decode(StreamCodec<? super ByteBuf, Payload> codec, byte[] bytes) {
        ByteBuf buf = Unpooled.wrappedBuffer(bytes == null ? new byte[0] : bytes);
        try {
            return codec.decode(buf);
        } finally {
            buf.release();
        }
    }

    public static final class NumenEnvelopeMessage implements IMessage {

        public String typeId;
        public byte[] data;

        public NumenEnvelopeMessage() {}

        public NumenEnvelopeMessage(String typeId, byte[] data) {
            this.typeId = typeId;
            this.data = data;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            this.typeId = PacketBuf.readUtf(buf, MAX_TYPE_ID_CHARS);
            this.data = PacketBuf.readByteArray(buf, MAX_ENVELOPE_BYTES);
        }

        @Override
        public void toBytes(ByteBuf buf) {
            PacketBuf.writeUtf(buf, this.typeId, MAX_TYPE_ID_CHARS);
            PacketBuf.writeByteArray(buf, this.data);
        }
    }

    public static final class ServerEnvelopeHandler implements IMessageHandler<NumenEnvelopeMessage, IMessage> {

        public ServerEnvelopeHandler() {}

        @Override
        public IMessage onMessage(NumenEnvelopeMessage message, MessageContext ctx) {
            try {
                handleFromClient(message, ctx);
            } catch (Throwable t) {
                Constants.LOG.error("[numen-net] failed handling C2S payload {}", message == null ? "null" : message.typeId, t);
            }
            return null;
        }
    }

    public static final class ClientEnvelopeHandler implements IMessageHandler<NumenEnvelopeMessage, IMessage> {

        public ClientEnvelopeHandler() {}

        @Override
        public IMessage onMessage(NumenEnvelopeMessage message, MessageContext ctx) {
            try {
                handleFromServer(message);
            } catch (Throwable t) {
                Constants.LOG.error("[numen-net] failed handling S2C payload {}", message == null ? "null" : message.typeId, t);
            }
            return null;
        }
    }
}
