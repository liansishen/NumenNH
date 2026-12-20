package com.liansishen.numen.api.network.payload;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.network.ClientPayloadSink;
import com.liansishen.numen.mcp.server.McpToken;

import io.netty.buffer.ByteBuf;

public record TokenOrderPayload(Order order) implements Payload {

    public sealed interface Order {

        record Create(McpToken.Role role, List<UUID> only, int days) implements Order {

            public Create {
                only = List.copyOf(only);
            }
        }

        record Mine() implements Order {}

        record Revoke(String id) implements Order {}
    }

    public static final PayloadType<TokenOrderPayload> TYPE = new PayloadType<>(new ResourceLocation(Constants.MOD_ID, "token_order"));

    public static final StreamCodec<ByteBuf, TokenOrderPayload> STREAM_CODEC = StreamCodec.of(
        TokenOrderPayload::write,
        TokenOrderPayload::read);

    private static final int CREATE = 0;
    private static final int MINE = 1;
    private static final int REVOKE = 2;

    @Override
    public PayloadType<TokenOrderPayload> type() {
        return TYPE;
    }

    private static void write(ByteBuf buf, TokenOrderPayload p) {
        if (p.order instanceof Order.Create create) {
            buf.writeByte(CREATE);
            PacketBuf.writeVarInt(buf, create.role().ordinal());
            PacketBuf.writeVarInt(buf, create.only().size());
            for (UUID id : create.only()) {
                PacketBuf.writeUUID(buf, id);
            }
            PacketBuf.writeVarInt(buf, create.days());
        } else if (p.order instanceof Order.Mine) {
            buf.writeByte(MINE);
        } else if (p.order instanceof Order.Revoke revoke) {
            buf.writeByte(REVOKE);
            PacketBuf.writeUtf(buf, revoke.id(), 256);
        }
    }

    private static TokenOrderPayload read(ByteBuf buf) {
        int kind = buf.readByte();
        return new TokenOrderPayload(switch (kind) {
            case CREATE -> {
                McpToken.Role role = McpToken.Role.values()[PacketBuf.readVarInt(buf)];
                int count = PacketBuf.readVarInt(buf);
                List<UUID> only = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    only.add(PacketBuf.readUUID(buf));
                }
                int days = PacketBuf.readVarInt(buf);
                yield new Order.Create(role, only, days);
            }
            case MINE -> new Order.Mine();
            case REVOKE -> new Order.Revoke(PacketBuf.readUtf(buf, 256));
            default -> throw new IllegalArgumentException("unknown token order " + kind);
        });
    }

    public static void handle(TokenOrderPayload p) {
        ClientPayloadSink.tokenOrder.accept(p);
    }
}
