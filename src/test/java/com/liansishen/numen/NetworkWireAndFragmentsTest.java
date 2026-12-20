package com.liansishen.numen;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import net.minecraft.util.ResourceLocation;

import org.junit.Test;

import com.liansishen.numen.api.compat.net.ByteBufCodecs;
import com.liansishen.numen.api.compat.net.Payload;
import com.liansishen.numen.api.compat.net.PayloadType;
import com.liansishen.numen.api.compat.net.StreamCodec;
import com.liansishen.numen.api.network.Fragments;
import com.liansishen.numen.api.network.UplinkBudget;
import com.liansishen.numen.api.network.Wire;
import com.liansishen.numen.api.network.payload.FragmentPayload;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

public class NetworkWireAndFragmentsTest {

    private record LargePayload(byte[] data) implements Payload, Wire.Fragmentable {

        static final PayloadType<LargePayload> TYPE = new PayloadType<>(new ResourceLocation("numen", "test_large"));
        static final StreamCodec<ByteBuf, LargePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.byteArray(Wire.MESSAGE_BYTES),
            LargePayload::data,
            LargePayload::new);

        @Override
        public PayloadType<? extends Payload> type() {
            return TYPE;
        }
    }

    @Test
    public void wireLimitsMatch1710SafeCeiling() {
        assertEquals(30_000, Wire.TO_CLIENT_PACKET);
        assertEquals(30_000, Wire.TO_SERVER_PACKET);
        assertTrue(Wire.TO_SERVER.holds(30_000));
        assertFalse(Wire.TO_SERVER.holds(30_001));
        assertTrue(Wire.TO_SERVER.carries(120_000));
    }

    @Test
    public void fragmentsCross120KbBothDirections() {
        byte[] bytes = new byte[120_000];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) (i * 17 + 3);
        }
        LargePayload sent = new LargePayload(bytes);
        List<Payload> cut = Fragments.packets(Wire.TO_SERVER, LargePayload.CODEC, sent, Unpooled::buffer);
        assertTrue("Expected multiple fragments, got " + cut.size(), cut.size() >= 4);

        LargePayload serverGot = Fragments.crossed(Wire.TO_SERVER, LargePayload.CODEC, sent);
        LargePayload clientGot = Fragments.crossed(Wire.TO_CLIENT, LargePayload.CODEC, sent);
        assertArrayEquals(bytes, serverGot.data());
        assertArrayEquals(bytes, clientGot.data());
    }

    @Test
    public void inboxRejectsShortNonLastAndOutOfOrderFragments() {
        Fragments.Inbox inbox = new Fragments.Inbox(Wire.TO_SERVER);
        int chunk = Fragments.chunkBytes(Wire.TO_SERVER);
        ResourceLocation kind = new ResourceLocation("numen", "test_large");

        FragmentPayload shortFirst = new FragmentPayload(
            FragmentPayload.TO_SERVER,
            10,
            0,
            2,
            Optional.of(kind),
            new byte[chunk - 1]);
        assertTrue(inbox.accept(shortFirst) instanceof Fragments.Rejected);

        FragmentPayload validFirst = new FragmentPayload(
            FragmentPayload.TO_SERVER,
            11,
            0,
            3,
            Optional.of(kind),
            new byte[chunk]);
        assertTrue(inbox.accept(validFirst) instanceof Fragments.Pending);

        FragmentPayload outOfOrder = new FragmentPayload(
            FragmentPayload.TO_SERVER,
            11,
            2,
            3,
            Optional.empty(),
            new byte[16]);
        assertTrue(inbox.accept(outOfOrder) instanceof Fragments.Rejected);
        assertEquals(0, inbox.assembling());
    }

    @Test
    public void uplinkBudgetEnforcesAndForgets() {
        AtomicLong clock = new AtomicLong(0L);
        UplinkBudget budget = new UplinkBudget(100, 100, clock::get);
        UUID player = UUID.randomUUID();
        assertTrue(budget.admit(player, 60));
        assertFalse(budget.admit(player, 60));
        clock.addAndGet(500_000_000L);
        assertTrue(budget.admit(player, 80));
        budget.forget(player);
        assertTrue(budget.admit(player, 100));
    }
}
