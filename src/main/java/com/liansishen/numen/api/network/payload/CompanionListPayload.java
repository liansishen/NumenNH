package com.liansishen.numen.api.network.payload;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.util.ResourceLocation;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.compat.net.PacketBuf;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.entity.Attendance;
import com.liansishen.numen.api.entity.CompanionOption;
import com.liansishen.numen.api.network.ClientPayloadSink;
import com.liansishen.numen.api.network.Wire;

import io.netty.buffer.ByteBuf;

public record CompanionListPayload(String worldId, List<Entry> companions, List<CompanionOption> options)
    implements Payload {

    public static final int MAX = 64;
    public static final int MAX_OPTIONS = 64;

    public record Entry(UUID uuid, String name, boolean creative, Attendance.Outside outside, String skinRef,
        Map<String, String> options) {

        public Entry {
            options = Map.copyOf(options);
        }

        static void write(ByteBuf buf, Entry e) {
            PacketBuf.writeUUID(buf, e.uuid);
            Wire.TO_CLIENT.text().encode(buf, e.name);
            buf.writeBoolean(e.creative);
            PacketBuf.writeVarInt(buf, e.outside.why().ordinal());
            Wire.TO_CLIENT.text().encode(buf, e.outside.reason());
            Wire.TO_CLIENT.text().encode(buf, e.skinRef);
            PacketBuf.writeVarInt(buf, e.options.size());
            e.options.forEach((k, v) -> {
                Wire.TO_CLIENT.text().encode(buf, k);
                Wire.TO_CLIENT.text().encode(buf, v);
            });
        }

        static Entry read(ByteBuf buf) {
            UUID uuid = PacketBuf.readUUID(buf);
            String name = Wire.TO_CLIENT.text().decode(buf);
            boolean creative = buf.readBoolean();
            int whyOrd = PacketBuf.readVarInt(buf);
            Attendance.Why[] whys = Attendance.Why.values();
            Attendance.Why why = whyOrd >= 0 && whyOrd < whys.length ? whys[whyOrd] : Attendance.Why.NONE;
            String reason = Wire.TO_CLIENT.text().decode(buf);
            String skinRef = Wire.TO_CLIENT.text().decode(buf);
            int optCount = Math.min(MAX_OPTIONS, PacketBuf.readVarInt(buf));
            Map<String, String> options = new LinkedHashMap<>(optCount);
            for (int i = 0; i < optCount; i++) {
                options.put(Wire.TO_CLIENT.text().decode(buf), Wire.TO_CLIENT.text().decode(buf));
            }
            return new Entry(uuid, name, creative, new Attendance.Outside(why, reason), skinRef, options);
        }
    }

    public static final PayloadType<CompanionListPayload> TYPE = new PayloadType<>(
        new ResourceLocation(Constants.MOD_ID, "companion_list"));

    public static final StreamCodec<ByteBuf, CompanionListPayload> STREAM_CODEC = StreamCodec.of(
        CompanionListPayload::write,
        CompanionListPayload::read);

    private static void write(ByteBuf buf, CompanionListPayload p) {
        Wire.TO_CLIENT.text().encode(buf, p.worldId());
        PacketBuf.writeVarInt(buf, p.companions().size());
        for (Entry entry : p.companions()) {
            Entry.write(buf, entry);
        }
        PacketBuf.writeVarInt(buf, p.options().size());
        for (CompanionOption option : p.options()) {
            Wire.TO_CLIENT.text().encode(buf, option.id());
            Wire.TO_CLIENT.text().encode(buf, option.nameKey());
            Wire.TO_CLIENT.text().encode(buf, option.icon());
            PacketBuf.writeVarInt(buf, option.choices().size());
            for (CompanionOption.Choice choice : option.choices()) {
                Wire.TO_CLIENT.text().encode(buf, choice.id());
                Wire.TO_CLIENT.text().encode(buf, choice.nameKey());
            }
            Wire.TO_CLIENT.text().encode(buf, option.fallback());
        }
    }

    private static CompanionListPayload read(ByteBuf buf) {
        String worldId = Wire.TO_CLIENT.text().decode(buf);
        int count = Math.min(MAX, PacketBuf.readVarInt(buf));
        List<Entry> companions = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            companions.add(Entry.read(buf));
        }
        int optCount = Math.min(MAX_OPTIONS, PacketBuf.readVarInt(buf));
        List<CompanionOption> options = new ArrayList<>(optCount);
        for (int i = 0; i < optCount; i++) {
            String id = Wire.TO_CLIENT.text().decode(buf);
            String nameKey = Wire.TO_CLIENT.text().decode(buf);
            String icon = Wire.TO_CLIENT.text().decode(buf);
            int choiceCount = Math.min(MAX_OPTIONS, PacketBuf.readVarInt(buf));
            List<CompanionOption.Choice> choices = new ArrayList<>(choiceCount);
            for (int c = 0; c < choiceCount; c++) {
                choices.add(new CompanionOption.Choice(
                    Wire.TO_CLIENT.text().decode(buf),
                    Wire.TO_CLIENT.text().decode(buf)));
            }
            String fallback = Wire.TO_CLIENT.text().decode(buf);
            options.add(new CompanionOption(id, nameKey, icon, choices, fallback));
        }
        return new CompanionListPayload(worldId, companions, options);
    }

    @Override
    public PayloadType<CompanionListPayload> type() {
        return TYPE;
    }

    public static void handle(CompanionListPayload p) {
        ClientPayloadSink.companionList.accept(p);
    }
}
