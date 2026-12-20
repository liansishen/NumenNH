package com.liansishen.numen.plugins.minecraft.tools.shape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.block.BlockChest;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockFurnace;
import net.minecraft.block.BlockLadder;
import net.minecraft.block.BlockRotatedPillar;
import net.minecraft.block.BlockStairs;
import net.minecraft.block.BlockTorch;

import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.plugins.minecraft.build.BuildStates;

/**
 * 1.7.10 方块 metadata 跟随 3×3 线性变换旋转/翻转：
 * 支持楼梯(方向与上下倒置)、原木/干草柱轴向、熔炉/箱子/梯子、火把以及门。
 */
final class BlockTurns {

    private static final Direction[] CARDINALS = {
        Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
    };
    private static final Direction[] SIX_DIRS = {
        Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP, Direction.DOWN
    };

    private BlockTurns() {}

    static List<String> turn(List<String> written, double[][] matrix) {
        Map<String, String> done = new HashMap<>();
        List<String> out = new ArrayList<>(written.size());
        for (String w : written) {
            out.add(done.computeIfAbsent(w, one -> turnOne(one, matrix)));
        }
        return out;
    }

    private static String turnOne(String written, double[][] m) {
        BlockState17 before = BuildStates.parse(written, true).blockState();
        BlockState17 after = turn(before, m);
        return after.equals(before) ? written : BuildStates.written(after);
    }

    static BlockState17 turn(BlockState17 state, double[][] m) {
        Block block = state.getBlock();
        int meta = state.meta();
        boolean upFlip = m[1][1] < 0;

        if (block instanceof BlockStairs) {
            int dirBits = meta & 3;
            int upside = meta & 4;
            Direction from = switch (dirBits) {
                case 0 -> Direction.EAST;
                case 1 -> Direction.WEST;
                case 2 -> Direction.SOUTH;
                default -> Direction.NORTH;
            };
            Direction to = closest(m, from, CARDINALS, false);
            int nextDir = switch (to == null ? from : to) {
                case EAST -> 0;
                case WEST -> 1;
                case SOUTH -> 2;
                default -> 3;
            };
            int nextUpside = upFlip ? (upside ^ 4) : upside;
            return BlockState17.of(block, nextDir | nextUpside);
        }

        if (block instanceof BlockRotatedPillar) {
            int type = meta & 3;
            int axisBits = meta & 12;
            Direction along = switch (axisBits) {
                case 4 -> Direction.EAST;
                case 8 -> Direction.NORTH;
                default -> Direction.UP;
            };
            Direction to = closest(m, along, SIX_DIRS, true);
            int nextAxis = switch (to == null ? along : to) {
                case EAST, WEST -> 4;
                case NORTH, SOUTH -> 8;
                default -> 0;
            };
            return BlockState17.of(block, type | nextAxis);
        }

        if (block instanceof BlockFurnace || block instanceof BlockChest || block instanceof BlockLadder) {
            int facing = meta & 7;
            Direction from = switch (facing) {
                case 2 -> Direction.NORTH;
                case 3 -> Direction.SOUTH;
                case 4 -> Direction.WEST;
                case 5 -> Direction.EAST;
                default -> null;
            };
            if (from != null) {
                Direction to = closest(m, from, CARDINALS, false);
                if (to != null) {
                    int next = switch (to) {
                        case NORTH -> 2;
                        case SOUTH -> 3;
                        case WEST -> 4;
                        default -> 5;
                    };
                    return BlockState17.of(block, (meta & ~7) | next);
                }
            }
            return state;
        }

        if (block instanceof BlockTorch) {
            Direction from = switch (meta) {
                case 1 -> Direction.EAST;
                case 2 -> Direction.WEST;
                case 3 -> Direction.SOUTH;
                case 4 -> Direction.NORTH;
                default -> null;
            };
            if (from != null) {
                Direction to = closest(m, from, CARDINALS, false);
                if (to != null) {
                    int next = switch (to) {
                        case EAST -> 1;
                        case WEST -> 2;
                        case SOUTH -> 3;
                        default -> 4;
                    };
                    return BlockState17.of(block, next);
                }
            }
            return state;
        }

        if (block instanceof BlockDoor && (meta & 8) == 0) {
            int dirBits = meta & 3;
            Direction from = switch (dirBits) {
                case 0 -> Direction.WEST;
                case 1 -> Direction.NORTH;
                case 2 -> Direction.EAST;
                default -> Direction.SOUTH;
            };
            Direction to = closest(m, from, CARDINALS, false);
            if (to != null) {
                int next = switch (to) {
                    case WEST -> 0;
                    case NORTH -> 1;
                    case EAST -> 2;
                    default -> 3;
                };
                return BlockState17.of(block, (meta & ~3) | next);
            }
        }

        return state;
    }

    private static Direction closest(double[][] m, Direction d, Direction[] candidates, boolean withY) {
        double vx = m[0][0] * d.getStepX() + m[0][1] * d.getStepY() + m[0][2] * d.getStepZ();
        double vy = withY ? (m[1][0] * d.getStepX() + m[1][1] * d.getStepY() + m[1][2] * d.getStepZ()) : 0;
        double vz = m[2][0] * d.getStepX() + m[2][1] * d.getStepY() + m[2][2] * d.getStepZ();
        double len = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (len < 1e-9) {
            return null;
        }
        Direction best = null;
        double bestDot = Double.NEGATIVE_INFINITY;
        for (Direction c : candidates) {
            double dot = (vx * c.getStepX() + vy * c.getStepY() + vz * c.getStepZ()) / len;
            if (dot >= bestDot) {
                bestDot = dot;
                best = c;
            }
        }
        return best;
    }
}
