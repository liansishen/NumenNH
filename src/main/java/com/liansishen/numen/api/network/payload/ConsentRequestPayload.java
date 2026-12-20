package com.liansishen.numen.api.network.payload;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.item.Item;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.permission.ConsentDesk;
import com.liansishen.numen.api.permission.ConsentItem;
import com.liansishen.numen.api.permission.ConsentRequest;
import com.liansishen.numen.permission.Verb;

import cpw.mods.fml.common.registry.GameData;
import io.netty.buffer.ByteBuf;

/**
 * Server -> Client: 同伴等待主人答复的征询请求或撤回通知。
 */
public record ConsentRequestPayload(UUID companion, long id, List<Line> lines, List<Remember> remember,
    List<Long> blocks, List<Integer> entities, long expiresAtGameTime, ConsentDesk.Withdrawal withdrawnBecause)
    implements Payload {

    public record Line(Verb kind, Item icon, IChatComponent name, int count, IChatComponent cause) {}

    public record Remember(Verb kind, IChatComponent what) {}

    public static final int MAX_OUTLINED_BLOCKS = 256;
    public static final int MAX_OUTLINED_ENTITIES = 32;

    public static final PayloadType<ConsentRequestPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "consent_request"));

    public static final StreamCodec<ByteBuf, ConsentRequestPayload> STREAM_CODEC = StreamCodec
        .of(ConsentRequestPayload::write, ConsentRequestPayload::read);

    private static volatile Consumer<ConsentRequestPayload> clientHandler = p -> {};

    public static void setClientHandler(Consumer<ConsentRequestPayload> handler) {
        clientHandler = handler != null ? handler : p -> {};
    }

    public static ConsentRequestPayload of(ConsentRequest request) {
        List<Long> blocks = new ArrayList<>();
        List<Integer> entities = new ArrayList<>();
        for (ConsentItem item : request.items()) {
            if (item.entityId() != ConsentItem.NO_ENTITY) {
                if (entities.size() < MAX_OUTLINED_ENTITIES) {
                    entities.add(item.entityId());
                }
            } else if (item.pos() != null && blocks.size() < MAX_OUTLINED_BLOCKS) {
                blocks.add(item.pos().asLong());
            }
        }
        List<Line> lines = new ArrayList<>();
        for (ConsentItem.Group group : ConsentItem.listing(request.items())) {
            ConsentItem head = group.head();
            lines.add(new Line(head.kind(), head.icon(), head.name(), group.count(), head.shownCause()));
        }
        List<Remember> remember = ConsentItem.remembered(request.items()).stream()
            .map(item -> new Remember(item.kind(), item.name()))
            .toList();
        return new ConsentRequestPayload(
            request.companion(),
            request.id(),
            lines,
            remember,
            blocks,
            entities,
            request.expiresAtGameTime(),
            null);
    }

    public static ConsentRequestPayload none(UUID companion, ConsentDesk.Withdrawal why) {
        return new ConsentRequestPayload(companion, 0L, List.of(), List.of(), List.of(), List.of(), 0L, why);
    }

    public boolean withdrawn() {
        return this.id == 0L;
    }

    private static void writeComponent(ByteBuf buf, IChatComponent component) {
        String json = IChatComponent.Serializer.func_150696_a(component != null ? component : McText.literal(""));
        PacketBuf.writeUtf(buf, json, 32767);
    }

    private static IChatComponent readComponent(ByteBuf buf) {
        String json = PacketBuf.readUtf(buf, 32767);
        try {
            IChatComponent parsed = IChatComponent.Serializer.func_150699_a(json);
            return parsed != null ? parsed : McText.literal("");
        } catch (RuntimeException ignored) {
            return McText.literal(json);
        }
    }

    private static void write(ByteBuf buf, ConsentRequestPayload p) {
        PacketBuf.writeUUID(buf, p.companion);
        PacketBuf.writeVarLong(buf, p.id);
        PacketBuf.writeVarInt(buf, p.lines.size());
        for (Line line : p.lines) {
            PacketBuf.writeVarInt(buf, line.kind().ordinal());
            buf.writeBoolean(line.icon() != null);
            if (line.icon() != null) {
                PacketBuf.writeUtf(buf, McRegistries.itemId(line.icon()), 256);
            }
            writeComponent(buf, line.name());
            PacketBuf.writeVarInt(buf, line.count());
            writeComponent(buf, line.cause());
        }
        PacketBuf.writeVarInt(buf, p.remember.size());
        for (Remember one : p.remember) {
            PacketBuf.writeVarInt(buf, one.kind().ordinal());
            writeComponent(buf, one.what());
        }
        PacketBuf.writeVarInt(buf, p.blocks.size());
        for (long b : p.blocks) {
            buf.writeLong(b);
        }
        PacketBuf.writeVarInt(buf, p.entities.size());
        for (int e : p.entities) {
            PacketBuf.writeVarInt(buf, e);
        }
        PacketBuf.writeVarLong(buf, p.expiresAtGameTime);
        buf.writeBoolean(p.withdrawnBecause != null);
        if (p.withdrawnBecause != null) {
            PacketBuf.writeVarInt(buf, p.withdrawnBecause.ordinal());
        }
    }

    private static ConsentRequestPayload read(ByteBuf buf) {
        UUID companion = PacketBuf.readUUID(buf);
        long id = PacketBuf.readVarLong(buf);
        Verb[] verbs = Verb.values();
        int n = PacketBuf.readVarInt(buf);
        List<Line> lines = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Verb kind = verbs[PacketBuf.readVarInt(buf)];
            Item icon = buf.readBoolean() ? GameData.getItemRegistry().getObject(PacketBuf.readUtf(buf, 256)) : null;
            IChatComponent name = readComponent(buf);
            int count = PacketBuf.readVarInt(buf);
            lines.add(new Line(kind, icon, name, count, readComponent(buf)));
        }
        n = PacketBuf.readVarInt(buf);
        List<Remember> remember = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            remember.add(new Remember(verbs[PacketBuf.readVarInt(buf)], readComponent(buf)));
        }
        n = PacketBuf.readVarInt(buf);
        List<Long> blocks = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            blocks.add(buf.readLong());
        }
        n = PacketBuf.readVarInt(buf);
        List<Integer> entities = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            entities.add(PacketBuf.readVarInt(buf));
        }
        long expiresAtGameTime = PacketBuf.readVarLong(buf);
        ConsentDesk.Withdrawal[] withdrawals = ConsentDesk.Withdrawal.values();
        ConsentDesk.Withdrawal why = buf.readBoolean() ? withdrawals[PacketBuf.readVarInt(buf)] : null;
        return new ConsentRequestPayload(companion, id, lines, remember, blocks, entities, expiresAtGameTime, why);
    }

    @Override
    public PayloadType<? extends Payload> type() {
        return TYPE;
    }

    public static void handle(ConsentRequestPayload p) {
        clientHandler.accept(p);
    }
}
