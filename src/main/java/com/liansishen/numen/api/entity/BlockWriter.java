package com.liansishen.numen.api.entity;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;

/**
 * 1.7.10 直接向世界格子写入方块状态的手（建造用），写入前同样经由 {@link ActionGate}。
 */
public final class BlockWriter {

    public sealed interface Write {

        record Written() implements Write {}

        record Unchanged() implements Write {}

        record Refused(Mouse.Refusal reason) implements Write {}

        Write WRITTEN = new Written();
        Write UNCHANGED = new Unchanged();
    }

    private final EntityPlayerMP body;

    public BlockWriter(EntityPlayerMP body) {
        this.body = body;
    }

    public Write write(BlockPos pos, BlockState17 desired, ItemStack placing) {
        WorldServer world = this.body.getServerForPlayer();
        BlockState17 standing = BlockState17.of(world, pos);
        if (this.body instanceof NumenPlayer companion) {
            if (!standing.isAir()) {
                Mouse.Refusal breakRefusal = Mouse.Refusal
                    .check(companion, world, ActionGate.Request.breakBlock(pos, standing));
                if (breakRefusal != null) {
                    return new Write.Refused(breakRefusal);
                }
            }
            Mouse.Refusal placeRefusal = Mouse.Refusal.check(
                companion,
                world,
                ActionGate.Request.placeBlock(pos, standing, Stacks.isEmpty(placing) ? null : placing.getItem()));
            if (placeRefusal != null) {
                return new Write.Refused(placeRefusal);
            }
        }
        if (!world.setBlock(pos.x(), pos.y(), pos.z(), desired.block(), desired.meta(), 3)) {
            return Write.UNCHANGED;
        }
        if (!Stacks.isEmpty(placing) && placing.hasTagCompound()
            && placing.getTagCompound().hasKey("BlockEntityTag", 10)) {
            TileEntity tile = world.getTileEntity(pos.x(), pos.y(), pos.z());
            if (tile != null) {
                NBTTagCompound tag = (NBTTagCompound) placing.getTagCompound().getCompoundTag("BlockEntityTag").copy();
                tag.setInteger("x", pos.x());
                tag.setInteger("y", pos.y());
                tag.setInteger("z", pos.z());
                tile.readFromNBT(tag);
                tile.markDirty();
            }
        }
        desired.block().onBlockPlacedBy(world, pos.x(), pos.y(), pos.z(), this.body, placing);
        world.notifyBlockOfNeighborChange(pos.x(), pos.y(), pos.z(), desired.block());
        return Write.WRITTEN;
    }

    public Write clear(BlockPos pos) {
        WorldServer world = this.body.getServerForPlayer();
        BlockState17 standing = BlockState17.of(world, pos);
        if (standing.isAir()) {
            return Write.WRITTEN;
        }
        if (this.body instanceof NumenPlayer companion) {
            Mouse.Refusal breakRefusal = Mouse.Refusal
                .check(companion, world, ActionGate.Request.breakBlock(pos, standing));
            if (breakRefusal != null) {
                return new Write.Refused(breakRefusal);
            }
        }
        return world.setBlockToAir(pos.x(), pos.y(), pos.z()) ? Write.WRITTEN : Write.UNCHANGED;
    }
}
