package com.liansishen.numen.api.compat;

/**
 * 16x16x16 区段坐标工具，替代 1.14+ {@code net.minecraft.core.SectionPos}。
 */
public final class SectionPos17 {

    private static final int PACKED_X_LENGTH = 22;
    private static final int PACKED_Z_LENGTH = 22;
    private static final int PACKED_Y_LENGTH = 20;
    private static final long PACKED_X_MASK = (1L << PACKED_X_LENGTH) - 1L;
    private static final long PACKED_Z_MASK = (1L << PACKED_Z_LENGTH) - 1L;
    private static final long PACKED_Y_MASK = (1L << PACKED_Y_LENGTH) - 1L;
    private static final int Z_OFFSET = PACKED_Y_LENGTH;
    private static final int X_OFFSET = PACKED_Y_LENGTH + PACKED_Z_LENGTH;

    private SectionPos17() {}

    public static int blockToSectionCoord(int coord) {
        return coord >> 4;
    }

    public static int sectionToBlockCoord(int sectionCoord) {
        return sectionCoord << 4;
    }

    public static long asLong(int sx, int sy, int sz) {
        long r = 0L;
        r |= ((long) sx & PACKED_X_MASK) << X_OFFSET;
        r |= ((long) sz & PACKED_Z_MASK) << Z_OFFSET;
        r |= (long) sy & PACKED_Y_MASK;
        return r;
    }

    public static long blockToSection(long packedBlockPos) {
        return asLong(
            blockToSectionCoord(BlockPos.getX(packedBlockPos)),
            blockToSectionCoord(BlockPos.getY(packedBlockPos)),
            blockToSectionCoord(BlockPos.getZ(packedBlockPos)));
    }

    public static int x(long packed) {
        return (int) (packed << (64 - X_OFFSET - PACKED_X_LENGTH) >> (64 - PACKED_X_LENGTH));
    }

    public static int y(long packed) {
        return (int) (packed << (64 - PACKED_Y_LENGTH) >> (64 - PACKED_Y_LENGTH));
    }

    public static int z(long packed) {
        return (int) (packed << (64 - Z_OFFSET - PACKED_Z_LENGTH) >> (64 - PACKED_Z_LENGTH));
    }
}
