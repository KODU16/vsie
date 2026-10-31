package com.kodu16.vsie.content.aeroie_custom;

import com.kodu16.vsie.content.worldobj.WorldObjToolItem;
import com.kodu16.vsie.registries.vsieItems;
import com.kodu16.vsie.utility.ItemStackNbt;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Five authoring shapes share a reversible tool cycle while retaining their existing saved item IDs. */
public final class CustomToolModes {
    public static final int COUNT = 5;
    private static final String STATES = "AeroIEAuthoringToolStates";
    private CustomToolModes() { }
    public static int index(ItemStack stack) {
        if (stack.isEmpty()) return -1;
        if (stack.is(vsieItems.CUSTOM_TURRET_TERMINAL.get())) return 0;
        if (stack.is(vsieItems.CUSTOM_DEVICE_PLACER.get())) return 1;
        if (stack.is(vsieItems.REGION_OBJ_EXPORT_TOOL.get())) return 2;
        if (stack.is(vsieItems.WORLD_OBJ_TOOL.get())) return WorldObjToolItem.symmetryMode(stack) ? 4 : 3;
        return -1;
    }
    public static Item item(int mode) {
        return switch (mode) {
            case 0 -> vsieItems.CUSTOM_TURRET_TERMINAL.get();
            case 1 -> vsieItems.CUSTOM_DEVICE_PLACER.get();
            case 2 -> vsieItems.REGION_OBJ_EXPORT_TOOL.get();
            case 3, 4 -> vsieItems.WORLD_OBJ_TOOL.get();
            default -> throw new IllegalArgumentException("Invalid authoring tool mode");
        };
    }
    public static ItemStack preview(int mode) {
        ItemStack result = new ItemStack(item(mode));
        if (mode >= 3) ItemStackNbt.update(result, tag -> tag.putBoolean("WorldObjSymmetryMode", mode == 4));
        return result;
    }
    private static String stateKey(int mode) { return Integer.toString(Math.min(mode, 3)); }
    public static ItemStack switchTo(ItemStack source, int target) {
        int current = index(source);
        if (current < 0 || target < 0 || target >= COUNT || source.getCount() != 1)
            throw new IllegalArgumentException("Invalid authoring tool switch");
        if (current == target) return source.copy();
        var active = ItemStackNbt.getOrCreate(source);
        var states = active.getCompound(STATES).copy();
        active.remove(STATES); // Never recursively nest previous mode snapshots.
        states.put(stateKey(current), active);
        var restored = states.getCompound(stateKey(target)).copy();
        states.remove(stateKey(target)); // Keep only inactive modes; do not duplicate the active definition.
        restored.put(STATES, states);
        if (target >= 3) restored.putBoolean("WorldObjSymmetryMode", target == 4);
        // All non-custom-data components, including the player's custom name, remain on the same tool.
        ItemStack result = source.transmuteCopy(item(target), 1);
        ItemStackNbt.set(result, restored);
        return result;
    }
}
