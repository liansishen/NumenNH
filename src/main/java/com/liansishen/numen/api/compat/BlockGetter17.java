package com.liansishen.numen.api.compat;

import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraftforge.common.util.ForgeDirection;

/**
 * 1.7.10 只读世界视图接口，替代 1.13+ {@code BlockGetter} 与 {@code LevelHeightAccessor}；
 * 继承 {@link IBlockAccess} 使寻路快照与叠加视图能直接传递给 {@code Faces} / {@code Replaceable} 等工具。
 */
public interface BlockGetter17 extends IBlockAccess {

    int MIN_BUILD_HEIGHT = 0;
    int BUILD_HEIGHT = 256;
    int MAX_BUILD_HEIGHT = 256;

    BlockState17 getBlockState(int x, int y, int z);

    default BlockState17 getBlockState(BlockPos pos) {
        return getBlockState(pos.x(), pos.y(), pos.z());
    }

    default BlockState17 getBlockState(BlockPos.Mutable pos) {
        return getBlockState(pos.x(), pos.y(), pos.z());
    }

    default FluidState17 getFluidState(int x, int y, int z) {
        return getBlockState(x, y, z).getFluidState();
    }

    default FluidState17 getFluidState(BlockPos pos) {
        return getFluidState(pos.x(), pos.y(), pos.z());
    }

    default FluidState17 getFluidState(BlockPos.Mutable pos) {
        return getFluidState(pos.x(), pos.y(), pos.z());
    }

    default TileEntity getBlockEntity(int x, int y, int z) {
        return null;
    }

    default TileEntity getBlockEntity(BlockPos pos) {
        return getBlockEntity(pos.x(), pos.y(), pos.z());
    }

    default World rawWorld() {
        return null;
    }

    default int getMinBuildHeight() {
        return MIN_BUILD_HEIGHT;
    }

    default int getHeight() {
        return BUILD_HEIGHT;
    }

    default int getMaxBuildHeight() {
        return getMinBuildHeight() + getHeight();
    }

    default boolean isOutsideBuildHeight(int y) {
        return y < getMinBuildHeight() || y >= getMaxBuildHeight();
    }

    default boolean isOutsideBuildHeight(BlockPos pos) {
        return isOutsideBuildHeight(pos.y());
    }

    default int getMinSection() {
        return SectionPos17.blockToSectionCoord(getMinBuildHeight());
    }

    default int getMaxSection() {
        return SectionPos17.blockToSectionCoord(getMaxBuildHeight() - 1) + 1;
    }

    default int getSectionsCount() {
        return getMaxSection() - getMinSection();
    }

    default int getSectionIndex(int y) {
        return getSectionIndexFromSectionY(SectionPos17.blockToSectionCoord(y));
    }

    default int getSectionIndexFromSectionY(int sectionY) {
        return sectionY - getMinSection();
    }

    default int getSectionYFromSectionIndex(int sectionIndex) {
        return sectionIndex + getMinSection();
    }

    // ==================== IBlockAccess 默认桥接 ====================

    @Override
    default Block getBlock(int x, int y, int z) {
        return getBlockState(x, y, z).block();
    }

    @Override
    default TileEntity getTileEntity(int x, int y, int z) {
        return getBlockEntity(x, y, z);
    }

    @Override
    default int getLightBrightnessForSkyBlocks(int x, int y, int z, int minBlockLight) {
        return 0;
    }

    @Override
    default int getBlockMetadata(int x, int y, int z) {
        return getBlockState(x, y, z).meta();
    }

    @Override
    default int isBlockProvidingPowerTo(int x, int y, int z, int directionIn) {
        return 0;
    }

    @Override
    default boolean isAirBlock(int x, int y, int z) {
        return getBlockState(x, y, z).isAir();
    }

    @Override
    default BiomeGenBase getBiomeGenForCoords(int x, int z) {
        return BiomeGenBase.plains;
    }

    @Override
    default boolean extendedLevelsInChunkCache() {
        return false;
    }

    @Override
    default boolean isSideSolid(int x, int y, int z, ForgeDirection side, boolean defaultValue) {
        BlockState17 st = getBlockState(x, y, z);
        if (st.isAir()) {
            return false;
        }
        return st.block().isOpaqueCube();
    }
}
