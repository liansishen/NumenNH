package com.liansishen.numen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.Vec3d;

public class CompatTypesTest {

    @Test
    public void blockPosOffsetsAndPackingRoundTrip() {
        BlockPos origin = new BlockPos(-12345, 72, 98765);
        long packed = origin.asLong();
        assertEquals(origin, BlockPos.of(packed));

        assertEquals(origin.offset(0, 2, 0), origin.above(2));
        assertEquals(origin.offset(0, -1, 0), origin.below());
        assertEquals(origin.offset(Direction.EAST, 3), origin.offset(3, 0, 0));
        assertEquals(new Vec3d(1.5D, 64.5D, -2.5D), new BlockPos(1, 64, -3).center());

        BlockPos.Mutable mutable = new BlockPos.Mutable(10, 20, 30);
        mutable.move(Direction.NORTH, 2).move(Direction.UP);
        assertEquals(new BlockPos(10, 21, 28), mutable.immutable());
    }

    @Test
    public void directionMappingIsConsistent() {
        for (Direction d : Direction.values()) {
            assertSame(d, Direction.fromIndex(d.index()));
            assertSame(d, d.opposite().opposite());
            assertSame(d, Direction.byName(d.getName()));
            assertSame(d, Direction.fromForge(d.toForge()));
        }
        assertTrue(Direction.UP.isVertical());
        assertFalse(Direction.UP.isHorizontal());
        assertTrue(Direction.NORTH.isHorizontal());
    }

    @Test
    public void vec3dMathAndDimensionParsing() {
        Vec3d a = new Vec3d(3.0D, 4.0D, 0.0D);
        assertEquals(5.0D, a.length(), 1.0E-9D);
        assertEquals(1.0D, a.normalize().length(), 1.0E-9D);
        assertEquals(Vec3d.ZERO, new Vec3d(0, 0, 0).normalize());
        assertEquals(new Vec3d(4.0D, 6.0D, 2.0D), a.add(1.0D, 2.0D, 2.0D));
        assertEquals(25.0D, a.dot(a), 1.0E-9D);

        assertEquals(0, McRegistries.parseDimensionId("minecraft:overworld"));
        assertEquals(-1, McRegistries.parseDimensionId("minecraft:the_nether"));
        assertEquals(1, McRegistries.parseDimensionId("minecraft:the_end"));
        assertEquals(42, McRegistries.parseDimensionId("dim:42"));
        assertEquals("dim:42", McRegistries.dimensionKey(42));
    }
}
