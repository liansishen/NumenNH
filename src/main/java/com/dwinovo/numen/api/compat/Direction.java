package com.dwinovo.numen.api.compat;

import java.util.Locale;

import net.minecraftforge.common.util.ForgeDirection;

/**
 * 六向枚举，替代 1.8+ {@code net.minecraft.core.Direction}，与 1.7.10 {@link ForgeDirection} 互通。
 */
public enum Direction {

    DOWN(0, 1, 0, -1, 0, "down", ForgeDirection.DOWN),
    UP(1, 0, 0, 1, 0, "up", ForgeDirection.UP),
    NORTH(2, 3, 0, 0, -1, "north", ForgeDirection.NORTH),
    SOUTH(3, 2, 0, 0, 1, "south", ForgeDirection.SOUTH),
    WEST(4, 5, -1, 0, 0, "west", ForgeDirection.WEST),
    EAST(5, 4, 1, 0, 0, "east", ForgeDirection.EAST);

    private static final Direction[] BY_INDEX = { DOWN, UP, NORTH, SOUTH, WEST, EAST };

    private final int index;
    private final int oppositeIndex;
    private final int stepX;
    private final int stepY;
    private final int stepZ;
    private final String name;
    private final ForgeDirection forge;

    Direction(int index, int oppositeIndex, int stepX, int stepY, int stepZ, String name, ForgeDirection forge) {
        this.index = index;
        this.oppositeIndex = oppositeIndex;
        this.stepX = stepX;
        this.stepY = stepY;
        this.stepZ = stepZ;
        this.name = name;
        this.forge = forge;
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
