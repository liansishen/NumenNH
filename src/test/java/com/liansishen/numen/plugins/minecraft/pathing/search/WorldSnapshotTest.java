package com.liansishen.numen.plugins.minecraft.pathing.search;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import com.liansishen.numen.api.compat.BlockPos;

public class WorldSnapshotTest {

    @Test
    public void testWorldSnapshotNibbleAndDynamicRadius() {
        byte[] data = new byte[] { (byte) 0xA3, (byte) 0x5F };
        assertEquals(0x3, WorldSnapshot.nibble(data, 0));
        assertEquals(0xA, WorldSnapshot.nibble(data, 1));
        assertEquals(0xF, WorldSnapshot.nibble(data, 2));
        assertEquals(0x5, WorldSnapshot.nibble(data, 3));

        BlockPos from = new BlockPos(0, 64, 0);
        assertEquals(WorldSnapshot.MIN_SEARCH_RADIUS, WorldSnapshot.radiusFor(from, Goals.at(new BlockPos(10, 64, 5))));
        assertEquals(5, WorldSnapshot.radiusFor(from, Goals.at(new BlockPos(35, 64, 0))));
        assertEquals(WorldSnapshot.SEARCH_RADIUS, WorldSnapshot.radiusFor(from, Goals.at(new BlockPos(200, 64, 0))));
        assertEquals(WorldSnapshot.SEARCH_RADIUS, WorldSnapshot.radiusFor(from, Goals.level(70)));
        assertEquals(WorldSnapshot.SEARCH_RADIUS, WorldSnapshot.radiusFor(from, null));
    }
}
