package com.liansishen.numen.plugins.minecraft.pathing.world;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.block.BlockAnvil;
import net.minecraft.block.BlockBed;
import net.minecraft.block.BlockBrewingStand;
import net.minecraft.block.BlockButton;
import net.minecraft.block.BlockCactus;
import net.minecraft.block.BlockCake;
import net.minecraft.block.BlockCarpet;
import net.minecraft.block.BlockCauldron;
import net.minecraft.block.BlockChest;
import net.minecraft.block.BlockDaylightDetector;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockEnchantmentTable;
import net.minecraft.block.BlockEndPortalFrame;
import net.minecraft.block.BlockEnderChest;
import net.minecraft.block.BlockFarmland;
import net.minecraft.block.BlockFence;
import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.BlockFire;
import net.minecraft.block.BlockFlowerPot;
import net.minecraft.block.BlockHopper;
import net.minecraft.block.BlockLadder;
import net.minecraft.block.BlockLever;
import net.minecraft.block.BlockLilyPad;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.BlockPane;
import net.minecraft.block.BlockPortal;
import net.minecraft.block.BlockPressurePlate;
import net.minecraft.block.BlockRailBase;
import net.minecraft.block.BlockRedstoneDiode;
import net.minecraft.block.BlockRedstoneWire;
import net.minecraft.block.BlockSign;
import net.minecraft.block.BlockSkull;
import net.minecraft.block.BlockSlab;
import net.minecraft.block.BlockSnow;
import net.minecraft.block.BlockSoulSand;
import net.minecraft.block.BlockStairs;
import net.minecraft.block.BlockTorch;
import net.minecraft.block.BlockTrapDoor;
import net.minecraft.block.BlockVine;
import net.minecraft.block.BlockWall;
import net.minecraft.block.BlockWeb;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.util.AxisAlignedBB;

import com.liansishen.numen.api.compat.BlockGetter17;
import com.liansishen.numen.api.compat.BlockState17;

/**
 * 1.7.10 无共享可变状态的纯函数碰撞箱推导，杜绝多线程并发写 {@code Block.minX..maxZ} 字段。
 * 所有返回的 {@link AxisAlignedBB} 坐标相对于该方块最小角 {@code (0, 0, 0)}。
 */
final class Boxes {

    enum Fill {
        EMPTY,
        WHOLE,
        PARTIAL
    }

    record Shape(AxisAlignedBB[] boxes, Fill fill) {}

    private static final AxisAlignedBB[] NONE = new AxisAlignedBB[0];
    private static final AxisAlignedBB[] FULL = { AxisAlignedBB.getBoundingBox(0, 0, 0, 1, 1, 1) };
    private static final Shape EMPTY = new Shape(NONE, Fill.EMPTY);
    private static final Shape WHOLE = new Shape(FULL, Fill.WHOLE);
    private static final Shape DYNAMIC = new Shape(NONE, null);

    private static final Shape SOUL_SAND = partial(0, 0, 0, 1, 0.875, 1);
    private static final Shape FARMLAND = partial(0, 0, 0, 1, 0.9375, 1);
    private static final Shape CACTUS = partial(0.0625, 0, 0.0625, 0.9375, 0.9375, 0.9375);
    private static final Shape BOTTOM_SLAB = partial(0, 0, 0, 1, 0.5, 1);
    private static final Shape TOP_SLAB = partial(0, 0.5, 0, 1, 1, 1);
    private static final Shape CARPET = partial(0, 0, 0, 1, 0.0625, 1);
    private static final Shape BED = partial(0, 0, 0, 1, 0.5625, 1);
    private static final Shape ENCHANT = partial(0, 0, 0, 1, 0.75, 1);
    private static final Shape DAYLIGHT = partial(0, 0, 0, 1, 0.375, 1);
    private static final Shape LILY_PAD = partial(0, 0, 0, 1, 0.015625, 1);
    private static final Shape CHEST = partial(0.0625, 0, 0.0625, 0.9375, 0.875, 0.9375);
    private static final Shape END_PORTAL_FRAME = partial(0, 0, 0, 1, 0.8125, 1);
    private static final Shape FLOWER_POT = partial(0.3125, 0, 0.3125, 0.6875, 0.375, 0.6875);
    private static final Shape DIODE = partial(0, 0, 0, 1, 0.125, 1);
    private static final Shape CAULDRON = new Shape(new AxisAlignedBB[] {
        AxisAlignedBB.getBoundingBox(0, 0, 0, 1, 0.3125, 1),
        AxisAlignedBB.getBoundingBox(0, 0, 0, 0.125, 1, 1),
        AxisAlignedBB.getBoundingBox(0.875, 0, 0, 1, 1, 1),
        AxisAlignedBB.getBoundingBox(0, 0, 0, 1, 1, 0.125),
        AxisAlignedBB.getBoundingBox(0, 0, 0.875, 1, 1, 1)
    }, Fill.PARTIAL);

    private static final StateTable<Shape> SHAPES = new StateTable<>(Boxes::staticShape);

    private Boxes() {}

    static AxisAlignedBB[] at(BlockGetter17 level, BodyStats body, int x, int y, int z, BlockState17 state,
        double feetY) {
        return shape(level, body, x, y, z, state, feetY).boxes();
    }

    static Shape shape(BlockGetter17 level, BodyStats body, int x, int y, int z, BlockState17 state, double feetY) {
        if (state == null || state.isAir()) {
            return EMPTY;
        }
        Shape known = SHAPES.of(state);
        if (known != DYNAMIC) {
            return known;
        }
        Block block = state.block();
        int meta = state.meta();
        if (block instanceof BlockDoor) {
            return doorShape(level, x, y, z, meta);
        }
        if (block instanceof BlockFence || block instanceof BlockWall) {
            return postShape(level, x, y, z, block, block instanceof BlockWall);
        }
        if (block instanceof BlockPane) {
            return paneShape(level, x, y, z, block);
        }
        if (block instanceof BlockChest) {
            return CHEST;
        }
        return fallbackShape(block);
    }

    static boolean empty(BlockState17 state) {
        if (state == null || state.isAir()) {
            return true;
        }
        Shape known = SHAPES.of(state);
        return known != DYNAMIC && known.fill() == Fill.EMPTY;
    }

    static boolean whole(BlockState17 state) {
        if (state == null || state.isAir()) {
            return false;
        }
        Shape known = SHAPES.of(state);
        return known != DYNAMIC && known.fill() == Fill.WHOLE;
    }

    private static Shape staticShape(BlockState17 state) {
        Block block = state.block();
        int meta = state.meta();
        if (state.isAir() || block == Blocks.air) {
            return EMPTY;
        }
        if (block instanceof BlockSoulSand) {
            return SOUL_SAND;
        }
        if (block instanceof BlockFarmland) {
            return FARMLAND;
        }
        if (block instanceof BlockCactus) {
            return CACTUS;
        }
        if (block instanceof BlockSlab slab) {
            if (slab.isOpaqueCube()) {
                return WHOLE;
            }
            return (meta & 8) != 0 ? TOP_SLAB : BOTTOM_SLAB;
        }
        if (block instanceof BlockStairs) {
            return stairsShape(meta);
        }
        if (block instanceof BlockDoor || block instanceof BlockFence || block instanceof BlockWall
            || block instanceof BlockPane) {
            return DYNAMIC;
        }
        if (block instanceof BlockTrapDoor) {
            return trapdoorShape(meta);
        }
        if (block instanceof BlockFenceGate) {
            return fenceGateShape(meta);
        }
        if (block instanceof BlockSnow) {
            int layers = meta & 7;
            if (layers == 0) {
                return EMPTY;
            }
            return partial(0, 0, 0, 1, layers * 0.125, 1);
        }
        if (block instanceof BlockCarpet) {
            return CARPET;
        }
        if (block instanceof BlockLadder) {
            return ladderShape(meta);
        }
        if (block instanceof BlockChest || block instanceof BlockEnderChest) {
            return CHEST;
        }
        if (block instanceof BlockBed) {
            return BED;
        }
        if (block instanceof BlockEnchantmentTable) {
            return ENCHANT;
        }
        if (block instanceof BlockDaylightDetector) {
            return DAYLIGHT;
        }
        if (block instanceof BlockLilyPad) {
            return LILY_PAD;
        }
        if (block instanceof BlockCauldron) {
            return CAULDRON;
        }
        if (block instanceof BlockHopper) {
            return partial(0, 0, 0, 1, 0.625, 1);
        }
        if (block instanceof BlockAnvil) {
            return (meta & 1) == 0 ? partial(0.125, 0, 0, 0.875, 1, 1) : partial(0, 0, 0.125, 1, 1, 0.875);
        }
        if (block instanceof BlockBrewingStand) {
            return new Shape(new AxisAlignedBB[] {
                AxisAlignedBB.getBoundingBox(0, 0, 0, 1, 0.125, 1),
                AxisAlignedBB.getBoundingBox(0.4375, 0, 0.4375, 0.5625, 0.875, 0.5625)
            }, Fill.PARTIAL);
        }
        if (block instanceof BlockEndPortalFrame) {
            return END_PORTAL_FRAME;
        }
        if (block instanceof BlockCake) {
            int bites = meta & 7;
            return partial((1 + bites * 2) / 16.0, 0, 0.0625, 0.9375, 0.5, 0.9375);
        }
        if (block instanceof BlockFlowerPot) {
            return FLOWER_POT;
        }
        if (block instanceof BlockSkull) {
            return partial(0.25, 0, 0.25, 0.75, 0.5, 0.75);
        }
        if (block instanceof BlockRedstoneDiode) {
            return DIODE;
        }
        if (isNoCollision(block)) {
            return EMPTY;
        }
        if (block.isOpaqueCube() && block.renderAsNormalBlock()) {
            return WHOLE;
        }
        return fallbackShape(block);
    }

    private static boolean isNoCollision(Block block) {
        Material mat = block.getMaterial();
        if (mat == Material.air || mat == Material.water || mat == Material.lava || mat == Material.plants
            || mat == Material.vine || mat == Material.fire || mat == Material.circuits || mat == Material.portal) {
            return true;
        }
        return block instanceof BlockLiquid
            || block instanceof BlockTorch
            || block instanceof BlockButton
            || block instanceof BlockLever
            || block instanceof BlockPressurePlate
            || block instanceof BlockRailBase
            || block instanceof BlockRedstoneWire
            || block instanceof BlockVine
            || block instanceof BlockFire
            || block instanceof BlockWeb
            || block instanceof BlockSign
            || block instanceof BlockPortal
            || block == Blocks.end_portal
            || block == Blocks.tallgrass
            || block == Blocks.deadbush
            || block == Blocks.double_plant
            || block == Blocks.yellow_flower
            || block == Blocks.red_flower
            || block == Blocks.reeds
            || block == Blocks.sapling
            || block == Blocks.brown_mushroom
            || block == Blocks.red_mushroom
            || block == Blocks.wheat
            || block == Blocks.carrots
            || block == Blocks.potatoes
            || block == Blocks.nether_wart;
    }

    private static Shape fallbackShape(Block block) {
        if (!block.getMaterial().blocksMovement()) {
            return EMPTY;
        }
        double minX = block.getBlockBoundsMinX();
        double minY = block.getBlockBoundsMinY();
        double minZ = block.getBlockBoundsMinZ();
        double maxX = block.getBlockBoundsMaxX();
        double maxY = block.getBlockBoundsMaxY();
        double maxZ = block.getBlockBoundsMaxZ();
        if (minX >= maxX || minY >= maxY || minZ >= maxZ) {
            return WHOLE;
        }
        if (minX == 0.0 && minY == 0.0 && minZ == 0.0 && maxX == 1.0 && maxY == 1.0 && maxZ == 1.0) {
            return WHOLE;
        }
        return partial(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static Shape stairsShape(int meta) {
        boolean upsideDown = (meta & 4) != 0;
        AxisAlignedBB slab = upsideDown
            ? AxisAlignedBB.getBoundingBox(0, 0.5, 0, 1, 1, 1)
            : AxisAlignedBB.getBoundingBox(0, 0, 0, 1, 0.5, 1);
        double y0 = upsideDown ? 0.0 : 0.5;
        double y1 = upsideDown ? 0.5 : 1.0;
        AxisAlignedBB step = switch (meta & 3) {
            case 0 -> AxisAlignedBB.getBoundingBox(0.5, y0, 0, 1, y1, 1); // east
            case 1 -> AxisAlignedBB.getBoundingBox(0, y0, 0, 0.5, y1, 1); // west
            case 2 -> AxisAlignedBB.getBoundingBox(0, y0, 0.5, 1, y1, 1); // south
            default -> AxisAlignedBB.getBoundingBox(0, y0, 0, 1, y1, 0.5); // north
        };
        return new Shape(new AxisAlignedBB[] { slab, step }, Fill.PARTIAL);
    }

    private static Shape trapdoorShape(int meta) {
        double t = 0.1875;
        if (!BlockTrapDoor.func_150118_d(meta)) {
            return (meta & 8) != 0 ? partial(0, 1 - t, 0, 1, 1, 1) : partial(0, 0, 0, 1, t, 1);
        }
        return switch (meta & 3) {
            case 0 -> partial(0, 0, 1 - t, 1, 1, 1);
            case 1 -> partial(0, 0, 0, 1, 1, t);
            case 2 -> partial(1 - t, 0, 0, 1, 1, 1);
            default -> partial(0, 0, 0, t, 1, 1);
        };
    }

    private static Shape fenceGateShape(int meta) {
        if (BlockFenceGate.isFenceGateOpen(meta)) {
            return EMPTY;
        }
        int dir = meta & 3;
        return (dir == 0 || dir == 2)
            ? partial(0, 0, 0.375, 1, 1.5, 0.625)
            : partial(0.375, 0, 0, 0.625, 1.5, 1);
    }

    private static Shape ladderShape(int meta) {
        double t = 0.125;
        return switch (meta) {
            case 2 -> partial(0, 0, 1 - t, 1, 1, 1);
            case 3 -> partial(0, 0, 0, 1, 1, t);
            case 4 -> partial(1 - t, 0, 0, 1, 1, 1);
            case 5 -> partial(0, 0, 0, t, 1, 1);
            default -> EMPTY;
        };
    }

    private static Shape doorShape(BlockGetter17 level, int x, int y, int z, int meta) {
        int full = doorFullMeta(level, x, y, z, meta);
        int facing = full & 3;
        boolean open = (full & 4) != 0;
        boolean hingeRight = (full & 16) != 0;
        double t = 0.1875;
        if (facing == 0) {
            if (!open) {
                return partial(0, 0, 0, t, 1, 1);
            }
            return !hingeRight ? partial(0, 0, 1 - t, 1, 1, 1) : partial(0, 0, 0, 1, 1, t);
        }
        if (facing == 1) {
            if (!open) {
                return partial(0, 0, 0, 1, 1, t);
            }
            return !hingeRight ? partial(0, 0, 0, t, 1, 1) : partial(1 - t, 0, 0, 1, 1, 1);
        }
        if (facing == 2) {
            if (!open) {
                return partial(1 - t, 0, 0, 1, 1, 1);
            }
            return !hingeRight ? partial(0, 0, 0, 1, 1, t) : partial(0, 0, 1 - t, 1, 1, 1);
        }
        if (!open) {
            return partial(0, 0, 1 - t, 1, 1, 1);
        }
        return !hingeRight ? partial(1 - t, 0, 0, 1, 1, 1) : partial(0, 0, 0, t, 1, 1);
    }

    static int doorFullMeta(BlockGetter17 level, int x, int y, int z, int meta) {
        int lower;
        int upper;
        if ((meta & 8) == 0) {
            lower = meta;
            upper = level != null ? level.getBlockState(x, y + 1, z).meta() : 0;
        } else {
            lower = level != null ? level.getBlockState(x, y - 1, z).meta() : 0;
            upper = meta;
        }
        return (lower & 7) | ((upper & 1) != 0 ? 16 : 0) | 8;
    }

    private static Shape postShape(BlockGetter17 level, int x, int y, int z, Block block, boolean wall) {
        double min = wall ? 0.25 : 0.375;
        double max = wall ? 0.75 : 0.625;
        boolean n = connectsPost(level, x, y, z - 1, block, wall);
        boolean s = connectsPost(level, x, y, z + 1, block, wall);
        boolean w = connectsPost(level, x - 1, y, z, block, wall);
        boolean e = connectsPost(level, x + 1, y, z, block, wall);
        if (n || s) {
            return partial(w ? 0 : min, 0, n ? 0 : min, e ? 1 : max, 1.5, s ? 1 : max);
        }
        return partial(w ? 0 : min, 0, min, e ? 1 : max, 1.5, max);
    }

    private static boolean connectsPost(BlockGetter17 level, int x, int y, int z, Block self, boolean wall) {
        if (level == null) {
            return false;
        }
        BlockState17 st = level.getBlockState(x, y, z);
        Block other = st.block();
        if (other == self || (wall && other instanceof BlockWall) || (!wall && other instanceof BlockFence)
            || other instanceof BlockFenceGate) {
            return true;
        }
        return other.getMaterial().isOpaque() && other.renderAsNormalBlock() && other.getMaterial() != Material.gourd;
    }

    private static Shape paneShape(BlockGetter17 level, int x, int y, int z, Block block) {
        boolean n = connectsPane(level, x, y, z - 1, block);
        boolean s = connectsPane(level, x, y, z + 1, block);
        boolean w = connectsPane(level, x - 1, y, z, block);
        boolean e = connectsPane(level, x + 1, y, z, block);
        List<AxisAlignedBB> out = new ArrayList<>(2);
        if ((!w || !e) && (w || e || n || s)) {
            if (w && !e) {
                out.add(AxisAlignedBB.getBoundingBox(0, 0, 0.4375, 0.5, 1, 0.5625));
            } else if (!w && e) {
                out.add(AxisAlignedBB.getBoundingBox(0.5, 0, 0.4375, 1, 1, 0.5625));
            }
        } else {
            out.add(AxisAlignedBB.getBoundingBox(0, 0, 0.4375, 1, 1, 0.5625));
        }
        if ((!n || !s) && (w || e || n || s)) {
            if (n && !s) {
                out.add(AxisAlignedBB.getBoundingBox(0.4375, 0, 0, 0.5625, 1, 0.5));
            } else if (!n && s) {
                out.add(AxisAlignedBB.getBoundingBox(0.4375, 0, 0.5, 0.5625, 1, 1));
            }
        } else {
            out.add(AxisAlignedBB.getBoundingBox(0.4375, 0, 0, 0.5625, 1, 1));
        }
        return new Shape(out.toArray(new AxisAlignedBB[0]), Fill.PARTIAL);
    }

    private static boolean connectsPane(BlockGetter17 level, int x, int y, int z, Block self) {
        if (level == null) {
            return false;
        }
        Block other = level.getBlockState(x, y, z).block();
        return other == self || other instanceof BlockPane || other.isOpaqueCube();
    }

    private static Shape partial(double x0, double y0, double z0, double x1, double y1, double z1) {
        return new Shape(new AxisAlignedBB[] { AxisAlignedBB.getBoundingBox(x0, y0, z0, x1, y1, z1) }, Fill.PARTIAL);
    }
}
