package com.liansishen.numen.api.compat;

import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;

/**
 * 1.7.10 五槽装备位（无副手）。
 *
 * <p>注意 1.7.10 两处索引顺序不同：
 * <ul>
 *   <li>{@code armorInventory[armorIndex]}：0=FEET, 1=LEGS, 2=CHEST, 3=HEAD</li>
 *   <li>{@code ItemArmor.armorType}：0=HEAD, 1=CHEST, 2=LEGS, 3=FEET</li>
 *   <li>{@code EntityLivingBase.getEquipmentInSlot(entitySlot)}：0=MAINHAND, 1=FEET, 2=LEGS, 3=CHEST, 4=HEAD</li>
 * </ul>
 */
public enum EquipSlot {

    MAINHAND("mainhand", false, -1, 0),
    FEET("feet", true, 0, 1),
    LEGS("legs", true, 1, 2),
    CHEST("chest", true, 2, 3),
    HEAD("head", true, 3, 4);

    private final String slotName;
    private final boolean armor;
    private final int armorIndex;
    private final int entitySlot;

    EquipSlot(String slotName, boolean armor, int armorIndex, int entitySlot) {
        this.slotName = slotName;
        this.armor = armor;
        this.armorIndex = armorIndex;
        this.entitySlot = entitySlot;
    }

    public String getName() {
        return this.slotName;
    }

    public boolean isArmor() {
        return this.armor;
    }

    /** {@code InventoryPlayer.armorInventory} 下标（0=FEET..3=HEAD）；主手为 -1。 */
    public int armorIndex() {
        return this.armorIndex;
    }

    /** {@code InventoryPlayer.getStackInSlot} 下标（36=FEET..39=HEAD）；主手为 -1。 */
    public int playerInventorySlot() {
        return this.armor ? 36 + this.armorIndex : -1;
    }

    /** {@code EntityLivingBase.getEquipmentInSlot} 槽位号（0=MAINHAND, 1=FEET..4=HEAD）。 */
    public int entitySlot() {
        return this.entitySlot;
    }

    /** 对应 {@code ItemArmor.armorType}（0=HEAD..3=FEET）；主手为 -1。 */
    public int itemArmorType() {
        return this.armor ? 3 - this.armorIndex : -1;
    }

    public static EquipSlot fromItemArmorType(int armorType) {
        return switch (armorType) {
            case 0 -> HEAD;
            case 1 -> CHEST;
            case 2 -> LEGS;
            case 3 -> FEET;
            default -> null;
        };
    }

    public static EquipSlot fromEntitySlot(int slot) {
        return switch (slot) {
            case 0 -> MAINHAND;
            case 1 -> FEET;
            case 2 -> LEGS;
            case 3 -> CHEST;
            case 4 -> HEAD;
            default -> null;
        };
    }

    public static EquipSlot forItem(ItemStack stack) {
        if (stack != null && stack.getItem() instanceof ItemArmor armor) {
            return fromItemArmorType(armor.armorType);
        }
        return null;
    }
}
