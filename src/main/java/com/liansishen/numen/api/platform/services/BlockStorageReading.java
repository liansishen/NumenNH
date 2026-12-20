package com.liansishen.numen.api.platform.services;

import java.util.List;

/**
 * 方块内容结构化读数（液体 mB，能量 FE）。
 */
public record BlockStorageReading(List<Exposed<ItemInventory>> items, List<Exposed<FluidTanks>> fluids,
    Energy energy) {

    public record ItemSlot(String id, long count) {

        public static final ItemSlot EMPTY = new ItemSlot("", 0);

        public boolean isEmpty() {
            return this.count <= 0 || this.id.isEmpty();
        }
    }

    public record ItemInventory(List<ItemSlot> slots) {}

    public record FluidTank(String id, long amountMb, long capacityMb) {}

    public record FluidTanks(List<FluidTank> tanks) {}

    public record Energy(long stored, long max, boolean accepts, boolean provides) {}

    public record Exposed<V>(List<String> sides, V storage) {}
}
