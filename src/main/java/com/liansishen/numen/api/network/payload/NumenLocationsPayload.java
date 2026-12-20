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
import com.liansishen.numen.api.network.Wire;

import io.netty.buffer.ByteBuf;

public record NumenLocationsPayload(List<Snapshot> snapshots) implements Payload {

    public record Snapshot(UUID uuid, boolean found, boolean loaded, double x, double y, double z,
        String dimension, float hp, float maxHp) {

        public static Snapshot notFound(UUID uuid) {
            return new Snapshot(uuid, false, false, 0, 0, 0, "", 0, 0);
        }

        public static Snapshot live(UUID uuid, double x, double y, double z, String dimension, float hp, float maxHp) {
            return new Snapshot(uuid, true, true, x, y, z, dimension, hp, maxHp);
        }

        public static Snapshot lastSeen(UUID uuid, double x, double y, double z, String dimension) {
            return new Snapshot(uuid, true, false, x, y, z, dimension, 0, 0);
        }

        static void write(ByteBuf buf, Snapshot s) {
            PacketBuf.writeUUID(buf, s.uuid());
            buf.writeBoolean(s.found());
            buf.writeBoolean(s.loaded());
            buf.writeDouble(s.x());
            buf.writeDouble(s.y());
            buf.writeDouble(s.z());
            Wire.TO_CLIENT.text().encode(buf, s.dimension());
            buf.writeFloat(s.hp());
            buf.writeFloat(s.maxHp());
        }

        static Snapshot read(ByteBuf buf) {
            return new Snapshot(
                PacketBuf.readUUID(buf),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                Wire.TO_CLIENT.text().decode(buf),
                buf.readFloat(),
                buf.readFloat());
        }
    }

    public static final PayloadType<NumenLocationsPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "numen_locations"));

    public static final StreamCodec<ByteBuf, NumenLocationsPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            PacketBuf.writeVarInt(buf, p.snapshots().size());
            for (Snapshot s : p.snapshots()) {
                Snapshot.write(buf, s);
            }
        },
        buf -> {
            int count = Math.min(LocateNumenPayload.MAX_UUIDS, PacketBuf.readVarInt(buf));
            List<Snapshot> out = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                out.add(Snapshot.read(buf));
            }
            return new NumenLocationsPayload(out);
        });

    @Override
    public PayloadType<NumenLocationsPayload> type() {
        return TYPE;
    }

    public static void handle(NumenLocationsPayload p) {
        ClientPayloadSink.locations.accept(p);
    }
}
