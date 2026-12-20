package com.liansishen.numen.plugins.minecraft.tools;

import net.minecraft.inventory.Container;

import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 1.7.10 容器界面搬运原语（{@code mode=1} Shift 快捷移动）。
 */
public final class ContainerOps {

    private ContainerOps() {}

    public record Move(int from, Integer to, Integer count) {}

    public static void step(Move m, NumenPlayer self) {
        Container menu = self.openContainer;
        if (m.to() != null) {
            MenuOps.dripInto(menu, self, m.from(), m.to(), m.count());
        } else {
            menu.slotClick(m.from(), 0, 1, self);
        }
    }
}
