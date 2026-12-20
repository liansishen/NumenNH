package com.liansishen.numen.plugins.minecraft.task.inventory;

import com.liansishen.numen.plugins.minecraft.FailureType;
import com.liansishen.numen.plugins.minecraft.PlayerInv;
import com.liansishen.numen.plugins.minecraft.task.base.AbstractCompanionTask;
import com.liansishen.numen.plugins.minecraft.tools.ContainerOps;
import com.liansishen.numen.plugins.minecraft.tools.ContainerSlots;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.task.TaskState;

import net.minecraft.inventory.Container;
import net.minecraft.inventory.SlotCrafting;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 在她打开的界面里按种类搬东西,是 {@code StationCompanionTask} 的子活:一刻一步({@link ContainerOps}),整叠够数就整叠挪到另一边,
 * 只要一部分就放进另一边一格空的或同样东西的格;界面那一侧限了格时,放进去总是落在那几格里。搬东西这一步不过权限层:能不能动这个容器
 * 里的东西,问在右键打开它的那一下。搬够了、这一种没了、另一边放不下了就收场,回执说搬了几件、为什么停在那儿。
 */
public final class GuiItemsCompanionTask extends AbstractCompanionTask<GuiItemsTaskRecord, Integer> {

    private int moved;
    /** 搬了的东西,按种类记件数,先搬的在前。 */
    private final Map<Item, Integer> kinds = new LinkedHashMap<>();
    /** 没搬够就停下时的缘由;搬够了或这一种搬完了是 null。 */
    private String stopped;
    private String done = "done";

    public GuiItemsCompanionTask(NumenPlayer player, GuiItemsTaskRecord record) {
        super(player, record);
    }

    @Override
    protected void onStart() {
    }

    @Override
    protected TaskState onTick() {
        Container menu = player.openContainer;
        if (menu == player.inventoryContainer) {
            // 取下来的东西让界面自己合上了(讲台的书取下,原版就关掉讲台):已经搬的算数
            if (moved > 0) {
                return finish();
            }
            fail("it closed before the work was done", FailureType.UNKNOWN);
            return TaskState.FAILED;
        }
        int left = r.count == null ? Integer.MAX_VALUE : r.count - moved;
        Slot from = left <= 0 ? null : source(menu);
        if (from == null) {
            return finish();
        }
        ContainerOps.Move move;
        // 界面那一侧限了格的放，或 ModularUI 容器的放（防止 Shift-click 误填入幽灵槽）：明确选非幽灵目标槽投放
        boolean forceTargeted = r.put && (r.slotted() || ContainerSlots.isModularContainer(menu));
        if (from.getStack().stackSize <= left && !forceTargeted) {
            move = new ContainerOps.Move(from.slotNumber, null, null);
        } else {
            Slot to = target(menu, from.getStack());
            if (to == null) {
                stopped = noRoom();
                return finish();
            }
            move = new ContainerOps.Move(from.slotNumber, to.slotNumber, Math.min(left, from.getStack().stackSize));
        }
        // 搬了几件看她背包里这一种变了多少,不看搬出来的那一格少了多少
        Item kind = from.getStack().getItem();
        int before = PlayerInv.count(player.inventory, kind);
        ContainerOps.step(move, player);
        int step = (PlayerInv.count(player.inventory, kind) - before) * (r.put ? -1 : 1);
        if (step <= 0) {
            stopped = noRoom();
            return finish();
        }
        moved += step;
        kinds.merge(kind, step, Integer::sum);
        return TaskState.RUNNING;
    }

    /** 这一步搬不动时说的那句:拿是她的背包放不下,放是对方满了或不收这种东西。 */
    private String noRoom() {
        if (!r.put) {
            return "your inventory has no room for " + itemName();
        }
        return (r.slotted() ? "that slot" : "it") + " is full or does not take " + itemName();
    }

    /** 搬够了、搬不动了:搬了的照实说;一件都没搬是失败。 */
    private TaskState finish() {
        if (moved == 0) {
            boolean none = stopped == null;
            fail(none ? (r.put ? "you carry no " + itemName() : "it holds no " + itemName())
                    : stopped, none ? FailureType.TARGET_LOST : FailureType.NO_SPACE);
            return TaskState.FAILED;
        }
        done = (r.put ? "put " : "took ") + moved + " " + itemName() + (r.put ? " in" : " out")
                + (r.count != null && moved < r.count ? " (" + r.count + " asked; "
                + (stopped != null ? stopped : (r.put ? "you had no more" : "it held no more")) + ")" : "") + ".";
        succeed();
        return TaskState.SUCCESS;
    }

    /** 搬出来的那一侧里第一格这种东西;没有是 null。放进去从她的背包搬,拿出来从界面那一侧搬。 */
    @SuppressWarnings("unchecked")
    private Slot source(Container menu) {
        for (Slot slot : (java.util.List<Slot>) menu.inventorySlots) {
            if (sourceSide(slot) && wanted(slot)) {
                return slot;
            }
        }
        return null;
    }

    /** 搬出来的那一侧的这一格里是不是这次要搬的:是要的那一种(不点名就是有东西),在界面那一侧时还得是限定的那几格。 */
    private boolean wanted(Slot slot) {
        ItemStack stack = slot.getStack();
        boolean kind = r.which == null ? !Stacks.isEmpty(stack) : r.which.matches(stack);
        if (!kind) {
            return false;
        }
        return r.put || (r.coversSlot(slot) && slot.canTakeStack(player));
    }

    /** 另一侧能放下一部分的一格:空的,或同样东西还没满;未显式限槽的投放遵循 MUI 优先级,显式限槽时可投 special/charger。 */
    @SuppressWarnings("unchecked")
    private Slot target(Container menu, ItemStack stack) {
        if (r.put && !r.slotted()) {
            for (Slot slot : ContainerSlots.preferredMachineInputSlots(menu, player)) {
                if (slot instanceof SlotCrafting || !slot.isItemValid(stack)) {
                    continue;
                }
                if (hasRoom(slot, stack)) {
                    return slot;
                }
            }
            return null;
        }
        for (Slot slot : (java.util.List<Slot>) menu.inventorySlots) {
            boolean isPlayer = ContainerSlots.isPlayerSlot(slot, player);
            if (isPlayer == r.put) {
                continue;
            }
            if (r.put && (!ContainerSlots.isInteractiveMachineSlot(slot) || !ContainerSlots.canInsert(slot))) {
                continue;
            }
            if (slot instanceof SlotCrafting || !slot.isItemValid(stack)
                    || (r.put && !r.coversSlot(slot))) {
                continue;
            }
            if (hasRoom(slot, stack)) {
                return slot;
            }
        }
        return null;
    }

    private static boolean hasRoom(Slot slot, ItemStack stack) {
        ItemStack there = slot.getStack();
        return Stacks.isEmpty(there) || Stacks.sameKind(there, stack)
                && there.stackSize < Math.min(slot.getSlotStackLimit(), stack.getMaxStackSize());
    }

    private boolean sourceSide(Slot slot) {
        boolean isPlayer = ContainerSlots.isPlayerSlot(slot, player);
        if (!isPlayer && !ContainerSlots.isInteractiveMachineSlot(slot)) {
            return false;
        }
        return isPlayer == r.put;
    }

    private String itemName() {
        return r.itemName();
    }

    /** 搬了的东西,按种类记件数,先搬的在前;一件都没搬是空表。 */
    public Map<Item, Integer> kinds() {
        return Collections.unmodifiableMap(kinds);
    }

    /** 搬了几件。 */
    @Override
    protected Integer value() {
        return moved;
    }

    /** No nav / overlay to release. */
    @Override
    protected void cleanup() {}

    @Override
    protected String successMessage() {
        return done;
    }

    @Override
    protected String timeoutMessage() {
        return "timed out after moving " + moved + " " + itemName();
    }

    @Override
    protected String cancelledMessage() {
        return "interrupted after moving " + moved + " " + itemName();
    }
}
