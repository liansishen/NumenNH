package com.liansishen.numen.api.task.chain;

import net.minecraft.block.material.Material;

import com.liansishen.numen.api.entity.Controls;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.task.reflex.Reflex;

/**
 * 水里的漂浮：没人在按驱动键且身体在水面附近（未整个人浸没）时按住跳跃。
 */
public final class FloatChain implements Reflex {

    private static final Controls.Key[] DRIVING = {
        Controls.Key.FORWARD, Controls.Key.BACK, Controls.Key.LEFT,
        Controls.Key.RIGHT, Controls.Key.JUMP, Controls.Key.SNEAK
    };

    private boolean pressed;

    public void release(NumenPlayer companion) {
        if (this.pressed) {
            companion.controls().release(Controls.Key.JUMP);
            this.pressed = false;
        }
    }

    public void assist(NumenPlayer companion) {
        for (Controls.Key key : DRIVING) {
            if (companion.controls().held(key)) {
                return;
            }
        }
        if (companion.mouse().digging()) {
            return;
        }
        // 1.7.10 无 FluidTags / getFluidHeight，改用 isInWater && !isInsideOfMaterial(Material.water)。
        if (companion.isInWater() && !companion.isInsideOfMaterial(Material.water)) {
            companion.controls().press(Controls.Key.JUMP);
            this.pressed = true;
        }
    }

    @Override
    public String id() {
        return "float";
    }

    @Override
    public String describe() {
        return "while idle in water you float at the surface instead of sinking; once fully under water you do not rise on your own";
    }
}
