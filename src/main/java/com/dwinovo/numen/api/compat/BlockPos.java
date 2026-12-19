package com.dwinovo.numen.api.compat;

import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.MathHelper;

/**
 * 不可变整数方块坐标，替代 1.8+ {@code net.minecraft.core.BlockPos}。
 */
public record BlockPos(int x, int y, int z) {

    public static final BlockPos ZERO = new BlockPos(0, 0, 0);

    private static final int PACKED_X_LENGTH = 26;
    private static final int PACKED_Z_LENGTH = 26;
    private static final int PACKED_Y_LENGTH = 12;
    private static final long PACKED_X_MASK = (1L << PACKED_X_LENGTH) - 1L;
    private static final long PACKED_Y_MASK = (1L << PACKED_Y_LENGTH) - 1L;
    private static final long PACKED_Z_MASK = (1L << PACKED_Z_LENGTH) - 1L;
    private static final int Z_OFFSET = PACKED_Y_LENGTH;
    private static final int X_OFFSET = PACKED_Y_LENGTH + PACKED_Z_LENGTH;

    public static BlockPos of(double x, double y, double z) {
        return new BlockPos(MathHelper.floor_double(x), MathHelper.floor_double(y), MathHelper.floor_double(z));
    }

    public static BlockPos of(Vec3d vec) {
        return of(vec.x(), vec.y(), vec.z());
    }

    public static BlockPos of(ChunkCoordinates coords) {
        return new BlockPos(coords.posX, coords.posY, coords.posZ);
    }

    public static BlockPos of(long packed) {
        int x = (int) (packed << (64 - X_OFFSET - PACKED_X_LENGTH) >> (64 - PACKED_X_LENGTH));
        int z = (int) (packed << (64 - Z_OFFSET - PACKED_Z_LENGTH) >> (64 - PACKED_Z_LENGTH));
        int y = (int) (packed << (64 - PACKED_Y_LENGTH) >> (64 - PACKED_Y_LENGTH));
        return new BlockPos(x, y, z);
    }

    public long asLong() {
        long r = 0L;
        r |= ((long) this.x & PACKED_X_MASK) << X_OFFSET;
        r |= ((long) this.z & PACKED_Z_MASK) << Z_OFFSET;
        r |= (long) this.y & PACKED_Y_MASK;
        return r;
    }

    public BlockPos offset(int dx, int dy, int dz) {
        if (dx == 0 && dy == 0 && dz == 0) {
            return this;
        }
        return new BlockPos(this.x + dx, this.y + dy, this.z + dz);
    }

    public BlockPos offset(Direction dir) {
        return offset(dir.stepX(), dir.stepY(), dir.stepZ());
    }

    public BlockPos relative(Direction dir) {
        return offset(dir);
    }

    public BlockPos immutable() {
        return this;
    }

    public BlockPos offset(Direction dir, int n) {
        if (n == 0) {
            return this;
        }
        return offset(dir.stepX() * n, dir.stepY() * n, dir.stepZ() * n);
    }

    public BlockPos above() {
        return above(1);
    }

    public BlockPos above(int n) {
        return offset(0, n, 0);
    }

    public BlockPos below() {
        return below(1);
    }

    public BlockPos below(int n) {
        return offset(0, -n, 0);
    }

    public BlockPos north() {
        return offset(Direction.NORTH);
    }

    public BlockPos south() {
        return offset(Direction.SOUTH);
    }

    public BlockPos west() {
        return offset(Direction.WEST);
    }

    public BlockPos east() {
        return offset(Direction.EAST);
    }

    public double distSqr(BlockPos other) {
        double dx = this.x - other.x;
        double dy = this.y - other.y;
        double dz = this.z - other.z;
        return dx * dx + dy * dy + dz * dz;
    }

    public double distSqr(double ox, double oy, double oz) {
        double dx = this.x - ox;
        double dy = this.y - oy;
        double dz = this.z - oz;
        return dx * dx + dy * dy + dz * dz;
    }

    public Vec3d center() {
        return new Vec3d(this.x + 0.5D, this.y + 0.5D, this.z + 0.5D);
    }

    public ChunkCoordinates toChunkCoordinates() {
        return new ChunkCoordinates(this.x, this.y, this.z);
    }

    public static final class Mutable {

        private int x;
        private int y;
        private int z;

        public Mutable() {}

        public Mutable(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public int x() {
            return this.x;
        }

        public int y() {
            return this.y;
        }

        public int z() {
            return this.z;
        }

        public Mutable set(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
            return this;
        }

        public Mutable setWithOffset(BlockPos base, Direction dir) {
            this.x = base.x + dir.stepX();
            this.y = base.y + dir.stepY();
            this.z = base.z + dir.stepZ();
            return this;
        }

        public Mutable move(Direction dir) {
            return move(dir, 1);
        }

        public Mutable move(Direction dir, int n) {
            this.x += dir.stepX() * n;
            this.y += dir.stepY() * n;
            this.z += dir.stepZ() * n;
            return this;
        }

        public BlockPos immutable() {
            return new BlockPos(this.x, this.y, this.z);
        }
    }
}
