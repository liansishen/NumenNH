package com.liansishen.numen.api.entity;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.data.ModLanguageData.Keys;

import io.netty.buffer.ByteBuf;

public record SummonSetup(Boolean creative) {

    public static final SummonSetup NONE = new SummonSetup(null);

    public static final StreamCodec<ByteBuf, SummonSetup> STREAM_CODEC = StreamCodec.of(
        (buf, setup) -> {
            if (setup.creative == null) {
                buf.writeByte(0);
            } else {
                buf.writeByte(setup.creative ? 2 : 1);
            }
        },
        buf -> switch (buf.readByte()) {
            case 1 -> new SummonSetup(false);
            case 2 -> new SummonSetup(true);
            default -> NONE;
        });

    public interface Checks {

        boolean mayChooseCreative();
    }

    public static Checks checks(EntityPlayerMP owner) {
        return () -> Companions.mayChooseCreative(owner);
    }

    public Prepared prepare(Checks checks, String name) {
        if (Boolean.TRUE.equals(creative) && !checks.mayChooseCreative()) {
            return Prepared.refused(McText.translatable(Keys.NOTICE_SUMMON_CREATIVE_DENIED, name));
        }
        return new Prepared(null, this);
    }

    public record Prepared(IChatComponent refusal, SummonSetup setup) {

        static Prepared refused(IChatComponent why) {
            return new Prepared(why, null);
        }

        public void apply(EntityPlayerMP owner, NumenPlayer body) {
            if (setup.creative() != null) {
                Companions.applyGameMode(owner, body, setup.creative());
            }
        }
    }
}
