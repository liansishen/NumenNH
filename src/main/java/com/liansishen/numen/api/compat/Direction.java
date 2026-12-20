package com.liansishen.numen.api.compat;

import java.util.Locale;

import net.minecraftforge.common.util.ForgeDirection;

/**
 * 六向枚举，替代 1.8+ {@code net.minecraft.core.Direction}，与 1.7.10 {@link ForgeDirection} 互通。
 */
public enum Direction {

    DOWN(0, 1, 0, -1, 0, "down", ForgeDirection.DOWN, Axis.Y, AxisDirection.NEGATIVE),
    UP(1, 0, 0, 1, 0, "up", ForgeDirection.UP, Axis.Y, AxisDirection.POSITIVE),
    NORTH(2, 3, 0, 0, -1, "north", ForgeDirection.NORTH, Axis.Z, AxisDirection.NEGATIVE),
    SOUTH(3, 2, 0, 0, 1, "south", ForgeDirection.SOUTH, Axis.Z, AxisDirection.POSITIVE),
    WEST(4, 5, -1, 0, 0, "west", ForgeDirection.WEST, Axis.X, AxisDirection.NEGATIVE),
    EAST(5, 4, 1, 0, 0, "east", ForgeDirection.EAST, Axis.X, AxisDirection.POSITIVE);

    public enum Axis {
        X,
        Y,
        Z;

        public double choose(double x, double y, double z) {
            return switch (this) {
                case X -> x;
                case Y -> y;
                case Z -> z;
            };
        }
    }

    public enum AxisDirection {
        POSITIVE(1),
        NEGATIVE(-1);

        private final int step;

        AxisDirection(int step) {
            this.step = step;
        }

        public int step() {
            return this.step;
        }
    }

    public static final Direction[] VALUES = values();
    public static final Direction[] HORIZONTAL = { NORTH, SOUTH, WEST, EAST };
    private static final Direction[] BY_INDEX = { DOWN, UP, NORTH, SOUTH, WEST, EAST };

    private final int index;
    private final int oppositeIndex;
    private final int stepX;
    private final int stepY;
    private final int stepZ;
    private final String name;
    private final ForgeDirection forge;
    private final Axis axis;
    private final AxisDirection axisDirection;

    Direction(int index, int oppositeIndex, int stepX, int stepY, int stepZ, String name, ForgeDirection forge,
        Axis axis, AxisDirection axisDirection) {
        this.index = index;
        this.oppositeIndex = oppositeIndex;
        this.stepX = stepX;
        this.stepY = stepY;
        this.stepZ = stepZ;
        this.name = name;
        this.forge = forge;
        this.axis = axis;
        this.axisDirection = axisDirection;
    }

    public int index() {
        return this.index;
    }

    public Direction opposite() {
        return BY_INDEX[this.oppositeIndex];
    }

    public int stepX() {
        return this.stepX;
    }

    public int stepY() {
        return this.stepY;
    }

    public int stepZ() {
        return this.stepZ;
    }

    public int getStepX() {
        return this.stepX;
    }

    public int getStepY() {
        return this.stepY;
    }

    public int getStepZ() {
        return this.stepZ;
    }

    public String getName() {
        return this.name;
    }

    public boolean isVertical() {
        return this == DOWN || this == UP;
    }

    public boolean isHorizontal() {
        return !isVertical();
    }

    public ForgeDirection toForge() {
        return this.forge;
    }

    public Axis axis() {
        return this.axis;
    }

    public AxisDirection axisDirection() {
        return this.axisDirection;
    }

    public static Direction getNearest(double x, double y, double z) {
        Direction best = NORTH;
        double bestDot = Double.NEGATIVE_INFINITY;
        for (Direction dir : VALUES) {
            double dot = x * dir.stepX + y * dir.stepY + z * dir.stepZ;
            if (dot > bestDot) {
                bestDot = dot;
                best = dir;
            }
        }
        return best;
    }

    public static Direction fromIndex(int index) {
        return BY_INDEX[Math.floorMod(index, BY_INDEX.length)];
    }

    public static Direction byName(String name) {
        if (name == null) {
            return null;
        }
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "down" -> DOWN;
            case "up" -> UP;
            case "north" -> NORTH;
            case "south" -> SOUTH;
            case "west" -> WEST;
            case "east" -> EAST;
            default -> null;
        };
    }

    public static Direction fromForge(ForgeDirection dir) {
        if (dir == null) {
            return null;
        }
        return switch (dir) {
            case DOWN -> DOWN;
            case UP -> UP;
            case NORTH -> NORTH;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            case EAST -> EAST;
            default -> null;
        };
    }
}
