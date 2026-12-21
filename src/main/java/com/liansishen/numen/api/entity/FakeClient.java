package com.liansishen.numen.api.entity;

import java.io.IOException;
import java.util.function.Consumer;

import net.minecraft.network.Packet;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S2BPacketChangeGameState;
import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.Constants;

import io.netty.buffer.Unpooled;

/**
 * 假人的“客户端那一半”：拦截服务端发来的聊天、通关事件与传送包。
 *
 * <p>1.7.10 中 {@code S02PacketChat.func_148915_c()} 与 {@code S2BPacketChangeGameState.func_149138_c()}
 * 为 {@code @SideOnly(Side.CLIENT)}，此处统一通过临时 {@link PacketBuffer} 调 {@code writePacketData} 安全解码。
 */
@com.liansishen.numen.api.Internal
public final class FakeClient {

    @FunctionalInterface
    public interface ServerMessageSink {

        void tell(NumenPlayer player, String text, boolean overlay, int repeats, int windowSeconds);
    }

    private static volatile ServerMessageSink serverMessageSink = (player, text, overlay, repeats, windowSec) -> Constants.LOG
        .debug("[numen] serverMessage to {} (overlay={}, repeats={}): {}", player.getUniqueID(), overlay, repeats, text);
    private static volatile Consumer<NumenPlayer> winGameSink = player -> {};

    private NumenPlayer player;
    private boolean pendingChunkSync;
    private final ServerMessages messages;
    private Consumer<IChatComponent> commandOutput;
    private int suppressChatDepth;
    private boolean arrived;

    FakeClient(NumenPlayer player) {
        this.player = player;
        this.messages = new ServerMessages(
            (text, overlay, repeats) -> serverMessageSink.tell(this.player, text, overlay, repeats,
                ServerMessages.WINDOW_TICKS / 20));
    }

    public static void setServerMessageSink(ServerMessageSink sink) {
        serverMessageSink = sink != null ? sink : (player, text, overlay, repeats, windowSec) -> {};
    }

    public static void setWinGameSink(Consumer<NumenPlayer> sink) {
        winGameSink = sink != null ? sink : player -> {};
    }

    FakeClient movedTo(NumenPlayer next) {
        this.player = next;
        return this;
    }

    NumenPlayer respawn() {
        return (NumenPlayer) this.player.packets().respawn();
    }

    public void onOutbound(Packet packet) {
        if (packet instanceof S08PacketPlayerPosLook) {
            this.pendingChunkSync = true;
        } else if (packet instanceof S2BPacketChangeGameState gameEvent) {
            int code = readGameStateCode(gameEvent);
            if (code == 4) {
                winGameSink.accept(this.player);
            }
        } else if (packet instanceof S02PacketChat chat) {
            IChatComponent component = readChatComponent(chat);
            if (component != null) {
                boolean overlay = !chat.func_148916_d();
                heard(component, overlay);
            }
        }
    }

    private static IChatComponent readChatComponent(S02PacketChat chat) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            chat.writePacketData(buf);
            String json = buf.readStringFromBuffer(32767);
            return IChatComponent.Serializer.func_150699_a(json);
        } catch (IOException | RuntimeException ex) {
            Constants.LOG.debug("[numen] failed to decode outbound S02PacketChat", ex);
            return null;
        } finally {
            buf.release();
        }
    }

    private static int readGameStateCode(S2BPacketChangeGameState packet) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            packet.writePacketData(buf);
            return buf.readUnsignedByte();
        } catch (IOException | RuntimeException ex) {
            Constants.LOG.debug("[numen] failed to decode outbound S2BPacketChangeGameState", ex);
            return -1;
        } finally {
            buf.release();
        }
    }

    void arrived() {
        this.arrived = true;
    }

    public boolean isArrived() {
        return this.arrived;
    }

    public void runCommand(Consumer<IChatComponent> output, Runnable command) {
        Consumer<IChatComponent> outer = this.commandOutput;
        this.commandOutput = output;
        try {
            command.run();
        } finally {
            this.commandOutput = outer;
        }
    }

    /** 抑制触发动作期间服务端发给假人的聊天刷屏（不影响 {@link #runCommand} 捕获）。 */
    public void runWithSuppressedChat(Runnable action) {
        this.suppressChatDepth++;
        try {
            action.run();
        } finally {
            this.suppressChatDepth--;
        }
    }

    private void heard(IChatComponent content, boolean overlay) {
        if (this.commandOutput != null) {
            this.commandOutput.accept(content);
            return;
        }
        if (this.suppressChatDepth > 0 || !this.arrived) {
            return;
        }
        String text = content.getUnformattedText();
        if (!this.player.isEntityAlive() && text.equals(this.player.deathMessage())) {
            return;
        }
        this.messages.heard(text, overlay, this.player.mcServer.getTickCounter());
    }

    public void answer() {
        this.messages.tick(this.player.mcServer.getTickCounter());
        if (!this.pendingChunkSync) {
            return;
        }
        this.pendingChunkSync = false;
        this.player.mcServer.getConfigurationManager().updatePlayerPertinentChunks(this.player);
    }
}
