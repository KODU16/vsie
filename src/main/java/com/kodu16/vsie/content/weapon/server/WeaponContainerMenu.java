package com.kodu16.vsie.content.weapon.server;

import com.kodu16.vsie.content.weapon.AbstractWeaponBlockEntity;
import com.kodu16.vsie.registries.ModMenuTypes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.SlotItemHandler;

public class WeaponContainerMenu extends AbstractContainerMenu {
    public static final int INTERNAL_SLOT_COUNT = 9;
    public static final int INTERNAL_SLOT_X = 33;
    public static final int INTERNAL_SLOT_Y = 118;
    public static final int PLAYER_INVENTORY_X = 33;
    public static final int PLAYER_INVENTORY_Y = 154;
    public static final int PLAYER_HOTBAR_Y = 212;
    private static final int PLAYER_INVENTORY_COLUMNS = 9;
    private static final int PLAYER_INVENTORY_ROWS = 3;
    private static final int PLAYER_INVENTORY_START_SLOT = 9;
    private static final int PLAYER_HOTBAR_START_SLOT = 0;

    private final AbstractWeaponBlockEntity blockEntity;
    private final boolean hasAmmoSlots;

    public WeaponContainerMenu(int id, Inventory playerInv, AbstractWeaponBlockEntity be) {
        super(ModMenuTypes.WEAPON_MENU.get(), id);
        this.blockEntity = be;
        this.hasAmmoSlots = be.hasAmmoInventorySlots();

        if (hasAmmoSlots) {
            // Function: non-energy weapons expose one horizontal 9-slot ammo row in the shared weapon GUI.
            for (int col = 0; col < internalCount(); col++) {
                this.addSlot(new SlotItemHandler(be, col, INTERNAL_SLOT_X + col % 9 * 18, outputY() + col / 9 * 18));
            }
            addPlayerInventorySlots(playerInv);
        }
    }

    private void addPlayerInventorySlots(Inventory playerInv) {
        // Function: ammo-fed weapons expose the player inventory so ammo can be moved without closing the GUI.
        for (int row = 0; row < PLAYER_INVENTORY_ROWS; row++) {
            for (int col = 0; col < PLAYER_INVENTORY_COLUMNS; col++) {
                this.addSlot(new Slot(playerInv, PLAYER_INVENTORY_START_SLOT + col + row * PLAYER_INVENTORY_COLUMNS,
                        PLAYER_INVENTORY_X + col * 18, inventoryY() + row * 18));
            }
        }
        for (int col = 0; col < PLAYER_INVENTORY_COLUMNS; col++) {
            this.addSlot(new Slot(playerInv, PLAYER_HOTBAR_START_SLOT + col,
                    PLAYER_INVENTORY_X + col * 18, hotbarY()));
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return !blockEntity.isRemoved();
    }

    public AbstractWeaponBlockEntity getBlockEntity() {
        return blockEntity;
    }

    // Reject shift-click merges into existing output stacks as well as empty slots.
    // Share coordinates between the menu slots and the client background.
    public int internalCount() { return isMining() ? 27 : INTERNAL_SLOT_COUNT; }
    public int outputY() { return isMining() ? 135 : INTERNAL_SLOT_Y; }
    public int inventoryY() { return isMining() ? 208 : PLAYER_INVENTORY_Y; }
    public int hotbarY() { return isMining() ? 266 : PLAYER_HOTBAR_Y; }

    public boolean isMining() {
        return blockEntity instanceof com.kodu16.vsie.content.aeroie_custom.CustomWeaponBlockEntity custom
                && custom.getDefinition().isMining();
    }

    public boolean hasAmmoSlots() {
        return hasAmmoSlots;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!hasAmmoSlots || index < 0 || index >= this.slots.size()) {
            return ItemStack.EMPTY;
        }

        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }

        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < internalCount()) {
            if (!moveItemStackTo(stack, internalCount(), this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (isMining() || !moveItemStackTo(stack, 0, internalCount(), false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }
}
