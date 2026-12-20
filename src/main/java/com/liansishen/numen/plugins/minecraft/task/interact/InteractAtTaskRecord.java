package com.liansishen.numen.plugins.minecraft.task.interact;
import com.liansishen.numen.api.task.Activity;
import com.liansishen.numen.plugins.minecraft.task.MouseButton;

import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.task.TaskRecord;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.McRegistries;
import net.minecraft.item.Item;
import net.minecraft.item.ItemFood;
import net.minecraft.init.Items;

/**
 * Typed descriptor for {@code use block} and {@code use item} — the point-aimed half of the native
 * crosshair interaction (the BLOCK and AIR columns of vanilla's
 * {@code startAttack}/{@code startUseItem}; the ENTITY column is {@code use entity}).
 *
 * <p>Aim at a world point and press a mouse button; the native raytrace resolves whatever
 * is actually under the aim:
 * <ul>
 *   <li>{@link Button#LEFT} (attack): break the block hit (held until gone); air = nothing.</li>
 *   <li>{@link Button#RIGHT} (use): activate the block hit (lever / door / modded machine), or
 *       — when the aim is clear air — use the held item in that direction (throw an ender
 *       pearl, eat, draw a bow).</li>
 * </ul>
 * {@code aim} null ({@code use item}) = use the body's CURRENT facing (in-air use with no target).
 * {@code holdTicks}: 0 = a single press; &gt;0 = hold that many ticks (modded crank / bow draw);
 * -1 = hold until the action self-completes or the task times out.
 * {@code sneak}: hold sneak while pressing ({@code --sneak}).
 */
public final class InteractAtTaskRecord extends TaskRecord<com.liansishen.numen.plugins.minecraft.tools.Clicks.Clicked> {

    /** Covers walking to the aim. */
    private static final long TIMEOUT_TICKS = 30 * 20;

    public final MouseButton button;
    public final BlockPos aim;     // null → current facing (in-air use)
    public final int holdTicks;
    public final Stacks.Which which;   // null → use whatever is already in hand; else take this kind in hand first
    public final boolean sneak;
    /**
     * 这一下打开的界面留着不合:只有 {@code StationCompanionTask} 这样派,它接着在那个界面里做事、做完自己合。别的点击是 false,
     * 点开了界面当场合上。
     */
    public final boolean keepsWindow;
    /** 显式指定的点击面；null 时自动选择朝向同伴的那一面。 */
    public final Direction face;

    public InteractAtTaskRecord(ServerCall source, MouseButton button, BlockPos aim, int holdTicks, Stacks.Which which,
                                boolean sneak, boolean keepsWindow) {
        this(source, button, aim, holdTicks, which, sneak, keepsWindow, null);
    }

    public InteractAtTaskRecord(ServerCall source, MouseButton button, BlockPos aim, int holdTicks, Stacks.Which which,
                                boolean sneak, boolean keepsWindow, Direction face) {
        super(source, source.her().getServerForPlayer().getTotalWorldTime() + TIMEOUT_TICKS);
        this.button = button;
        this.aim = aim != null ? aim.immutable() : null;
        this.holdTicks = holdTicks;
        this.which = which;
        this.sneak = sneak;
        this.keepsWindow = keepsWindow;
        this.face = face;
    }

    /**
     * Why {@code item} must not be used through the fake-player body, or {@code null} if it's fine.
     * The companion is a WORLD actuator: a consumable would feed the fake player (no heal, wasted),
     * and an ender pearl's landing teleports its OWNER — body-bound and undefined for a fake player.
     */
    public static String bodyBoundReason(Item item) {
        if (item == null) {
            return null;
        }
        if (item instanceof ItemFood) {
            return McRegistries.itemId(item).replace("minecraft:", "")
                    + " is a consumable — use minecraft.eat (using it through the world body wouldn't heal you).";
        }
        if (item == Items.ender_pearl) {
            return "ender_pearl teleportation is body-bound and not supported — to travel use minecraft.walk, "
                    + "to find a stronghold use minecraft.find_structure(\"minecraft:stronghold\").";
        }
        return null;
    }

    @Override
    public String describe() {
        return getToolName() + " " + (button == MouseButton.LEFT ? "left" : "right")
                + (which != null ? " " + McRegistries.itemId(which.item()).replace("minecraft:", "") : "")
                + (aim != null ? " @" + aim.x() + "," + aim.y() + "," + aim.z() : " (forward)")
                + (holdTicks != 0 ? " hold=" + holdTicks : "") + (sneak ? " sneak" : "");
    }

    /** 给主人看的一句(头顶气泡、档案页),客户端按当前语言翻;{@link #describe()} 是给模型的。 */
    @Override
    public Activity activity() {
        String side = button == MouseButton.LEFT ? "left" : "right";
        return aim == null ? Activity.of("numen_minecraft.activity.click_ahead_" + side)
                : Activity.of("numen_minecraft.activity.click_block_" + side, aim.x(), aim.y(), aim.z());
    }
}
