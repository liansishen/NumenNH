package com.liansishen.numen.plugins.minecraft.tools;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.Slot;

/**
 * 1.7.10 容器槽位兼容助手：通过缓存反射零硬依赖识别 ModularUI 1 / ModularUI 2 的包装玩家槽位、幽灵槽与容器类型。
 */
public final class ContainerSlots {

    private static volatile boolean init;

    // ModularUI 2
    private static Class<?> mui2ContainerClass;
    private static Method mui2GetShiftClickSlots;
    private static Class<?> mui2SlotClass;
    private static Method mui2IsPlayerSlot;
    private static Method mui2GetPlayerSlotPlayer;
    private static Method mui2IsPhantom;
    private static Method mui2IsCanPut;
    private static Method mui2IsCanTake;

    // ModularUI 1
    private static Class<?> mui1ContainerClass;
    private static Class<?> mui1BaseSlotClass;
    private static Method mui1IsPhantom;
    private static Method mui1IsCanInsert;
    private static Method mui1GetShiftClickPriority;
    private static Class<?> mui1SlotHandlerClass;
    private static Method mui1GetItemHandler;
    private static Class<?> mui1PlayerMainInvClass;
    private static Method mui1GetInventoryPlayer;
    private static Class<?> mui1InvWrapperClass;
    private static Method mui1GetSourceInventory;
    private static Class<?> mui1RangedWrapperClass;
    private static Method mui1GetCompose;

    private ContainerSlots() {}

    public static boolean isPlayerSlot(Slot slot, EntityPlayer player) {
        if (slot == null || player == null) {
            return false;
        }
        if (slot.inventory == player.inventory) {
            return true;
        }
        ensureInit();
        if (mui2SlotClass != null && mui2SlotClass.isInstance(slot)) {
            try {
                if (Boolean.TRUE.equals(mui2IsPlayerSlot.invoke(null, slot))) {
                    Object owner = mui2GetPlayerSlotPlayer != null ? mui2GetPlayerSlotPlayer.invoke(null, slot) : null;
                    return owner == null || owner == player;
                }
            } catch (Throwable ignored) {}
        }
        if (mui1SlotHandlerClass != null && mui1SlotHandlerClass.isInstance(slot) && mui1GetItemHandler != null) {
            try {
                Object handler = mui1GetItemHandler.invoke(slot);
                if (handler != null && matchesPlayerInventoryMui1(handler, player.inventory)) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        try {
            return slot.isSlotInInventory(player.inventory, slot.getSlotIndex());
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    public static boolean isPhantomSlot(Slot slot) {
        if (slot == null) {
            return false;
        }
        ensureInit();
        if (mui2SlotClass != null && mui2SlotClass.isInstance(slot) && mui2IsPhantom != null) {
            try {
                return Boolean.TRUE.equals(mui2IsPhantom.invoke(slot));
            } catch (Throwable ignored) {}
        }
        if (mui1BaseSlotClass != null && mui1BaseSlotClass.isInstance(slot) && mui1IsPhantom != null) {
            try {
                return Boolean.TRUE.equals(mui1IsPhantom.invoke(slot));
            } catch (Throwable ignored) {}
        }
        return false;
    }

    public static boolean isInteractiveMachineSlot(Slot slot) {
        if (slot == null || !slot.func_111238_b()) {
            return false;
        }
        return !isPhantomSlot(slot);
    }

    public static boolean isModularContainer(Container menu) {
        if (menu == null) {
            return false;
        }
        ensureInit();
        return (mui2ContainerClass != null && mui2ContainerClass.isInstance(menu))
            || (mui1ContainerClass != null && mui1ContainerClass.isInstance(menu));
    }

    public static boolean canInsert(Slot slot) {
        if (slot == null) {
            return false;
        }
        ensureInit();
        if (mui2SlotClass != null && mui2SlotClass.isInstance(slot) && mui2IsCanPut != null) {
            try {
                return Boolean.TRUE.equals(mui2IsCanPut.invoke(slot));
            } catch (Throwable ignored) {}
        }
        if (mui1BaseSlotClass != null && mui1BaseSlotClass.isInstance(slot) && mui1IsCanInsert != null) {
            try {
                return Boolean.TRUE.equals(mui1IsCanInsert.invoke(slot));
            } catch (Throwable ignored) {}
        }
        return true;
    }

    /**
     * 按容器自身的 Shift-click 优先级返回适合自动投料的机器侧非幽灵槽位列表。
     * <p>
     * MUI2 直接读取 {@code ModularContainer.getShiftClickSlots()}（天然排除未注册进槽位组的 special/charger/circuit 等槽）；
     * MUI1 排除 {@code isPhantom}、{@code !isCanInsert} 与 {@code shiftClickPriority == Integer.MIN_VALUE}（disableShiftInsert）
     * 并按 {@code shiftClickPriority} 降序排列。
     */
    @SuppressWarnings("unchecked")
    public static List<Slot> preferredMachineInputSlots(Container menu, EntityPlayer player) {
        List<Slot> out = new ArrayList<>();
        if (menu == null) {
            return out;
        }
        ensureInit();
        if (mui2ContainerClass != null && mui2ContainerClass.isInstance(menu) && mui2GetShiftClickSlots != null) {
            try {
                Object raw = mui2GetShiftClickSlots.invoke(menu);
                if (raw instanceof List<?> list) {
                    for (Object obj : list) {
                        if (obj instanceof Slot s && !isPlayerSlot(s, player) && isInteractiveMachineSlot(s)
                            && canInsert(s)) {
                            out.add(s);
                        }
                    }
                    return out;
                }
            } catch (Throwable ignored) {}
        }
        if (mui1ContainerClass != null && mui1ContainerClass.isInstance(menu)) {
            List<ScoredSlot> ranked = new ArrayList<>();
            int order = 0;
            for (Slot s : (List<Slot>) menu.inventorySlots) {
                if (isPlayerSlot(s, player) || !isInteractiveMachineSlot(s) || !canInsert(s)) {
                    order++;
                    continue;
                }
                int prio = 0;
                if (mui1BaseSlotClass != null && mui1BaseSlotClass.isInstance(s) && mui1GetShiftClickPriority != null) {
                    try {
                        prio = ((Number) mui1GetShiftClickPriority.invoke(s)).intValue();
                        if (prio == Integer.MIN_VALUE) {
                            order++;
                            continue;
                        }
                    } catch (Throwable ignored) {}
                }
                ranked.add(new ScoredSlot(s, prio, order++));
            }
            ranked.sort(Comparator.comparingInt((ScoredSlot a) -> -a.priority).thenComparingInt(a -> a.order));
            for (ScoredSlot entry : ranked) {
                out.add(entry.slot);
            }
            return out;
        }
        for (Slot s : (List<Slot>) menu.inventorySlots) {
            if (!isPlayerSlot(s, player) && isInteractiveMachineSlot(s) && canInsert(s)) {
                out.add(s);
            }
        }
        return out;
    }

    private record ScoredSlot(Slot slot, int priority, int order) {}

    private static boolean matchesPlayerInventoryMui1(Object handler, IInventory playerInv) throws Exception {
        if (mui1PlayerMainInvClass != null && mui1PlayerMainInvClass.isInstance(handler)
            && mui1GetInventoryPlayer != null) {
            return mui1GetInventoryPlayer.invoke(handler) == playerInv;
        }
        if (mui1InvWrapperClass != null && mui1InvWrapperClass.isInstance(handler) && mui1GetSourceInventory != null) {
            return mui1GetSourceInventory.invoke(handler) == playerInv;
        }
        if (mui1RangedWrapperClass != null && mui1RangedWrapperClass.isInstance(handler) && mui1GetCompose != null) {
            Object composed = mui1GetCompose.invoke(handler);
            if (composed != null && mui1InvWrapperClass != null && mui1InvWrapperClass.isInstance(composed)
                && mui1GetSourceInventory != null) {
                return mui1GetSourceInventory.invoke(composed) == playerInv;
            }
        }
        return false;
    }

    private static void ensureInit() {
        if (init) {
            return;
        }
        synchronized (ContainerSlots.class) {
            if (init) {
                return;
            }
            // ModularUI 2
            mui2ContainerClass = findClass("com.cleanroommc.modularui.screen.ModularContainer");
            if (mui2ContainerClass != null) {
                mui2GetShiftClickSlots = findMethod(mui2ContainerClass, "getShiftClickSlots");
            }
            Class<?> m2Slot = findClass("com.cleanroommc.modularui.widgets.slot.ModularSlot");
            if (m2Slot != null) {
                mui2SlotClass = m2Slot;
                mui2IsPlayerSlot = findMethod(m2Slot, "isPlayerSlot", Slot.class);
                mui2GetPlayerSlotPlayer = findMethod(m2Slot, "getPlayerSlotPlayer", Slot.class);
                mui2IsPhantom = findMethod(m2Slot, "isPhantom");
                mui2IsCanPut = findMethod(m2Slot, "isCanPut");
                mui2IsCanTake = findMethod(m2Slot, "isCanTake");
            }
            // ModularUI 1
            mui1ContainerClass = findClass("com.gtnewhorizons.modularui.common.internal.wrapper.ModularUIContainer");
            Class<?> m1Base = findClass("com.gtnewhorizons.modularui.common.internal.wrapper.BaseSlot");
            if (m1Base != null) {
                mui1BaseSlotClass = m1Base;
                mui1IsPhantom = findMethod(m1Base, "isPhantom");
                mui1IsCanInsert = findMethod(m1Base, "isCanInsert");
                mui1GetShiftClickPriority = findMethod(m1Base, "getShiftClickPriority");
            }
            Class<?> m1HandlerSlot = findClass("com.gtnewhorizons.modularui.api.forge.SlotItemHandler");
            if (m1HandlerSlot != null) {
                mui1SlotHandlerClass = m1HandlerSlot;
                mui1GetItemHandler = findMethod(m1HandlerSlot, "getItemHandler");
            }
            Class<?> m1PlayerMain = findClass("com.gtnewhorizons.modularui.api.forge.PlayerMainInvWrapper");
            if (m1PlayerMain != null) {
                mui1PlayerMainInvClass = m1PlayerMain;
                mui1GetInventoryPlayer = findMethod(m1PlayerMain, "getInventoryPlayer");
            }
            Class<?> m1Inv = findClass("com.gtnewhorizons.modularui.api.forge.InvWrapper");
            if (m1Inv != null) {
                mui1InvWrapperClass = m1Inv;
                mui1GetSourceInventory = findMethod(m1Inv, "getSourceInventory");
            }
            Class<?> m1Ranged = findClass("com.gtnewhorizons.modularui.api.forge.RangedWrapper");
            if (m1Ranged != null) {
                mui1RangedWrapperClass = m1Ranged;
                mui1GetCompose = findMethod(m1Ranged, "getCompose");
            }
            init = true;
        }
    }

    private static Class<?> findClass(String name) {
        try {
            return Class.forName(name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findMethod(Class<?> type, String name, Class<?>... params) {
        try {
            return type.getMethod(name, params);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
