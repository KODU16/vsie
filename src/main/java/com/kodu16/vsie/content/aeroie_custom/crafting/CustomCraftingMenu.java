package com.kodu16.vsie.content.aeroie_custom.crafting;

import com.kodu16.vsie.content.aeroie_custom.*;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.network.aeroie_custom.CustomCraftingPackets;
import com.kodu16.vsie.registries.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import java.util.*;

/** A real inventory menu; the server checks all costs before changing any player slot. */
public final class CustomCraftingMenu extends AbstractContainerMenu {
    // Keep server inventory slots aligned with the six-row browser's enlarged client layout.
    public static final int BROWSER_ROWS = 6, BROWSER_ROW_HEIGHT = 24;
    public static final int BROWSER_HEIGHT = BROWSER_ROWS * BROWSER_ROW_HEIGHT + 4;
    public static final int EXTRA_HEIGHT = (BROWSER_ROWS - 3) * BROWSER_ROW_HEIGHT;
    public static final int WIDTH = 360, HEIGHT = 240 + EXTRA_HEIGHT;
    public static final int INV_X = 12, INV_Y = 149 + EXTRA_HEIGHT, HOTBAR_Y = 207 + EXTRA_HEIGHT;
    private final BlockPos pos;
    private final List<CustomDeviceDefinition> definitions;
    public CustomCraftingMenu(int id, Inventory inventory, BlockPos pos, List<CustomDeviceDefinition> definitions) {
        super(ModMenuTypes.CUSTOM_CRAFTING_MENU.get(), id);
        this.pos = pos.immutable(); this.definitions = new ArrayList<>(definitions);
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, 9 + row * 9 + col, INV_X + col * 18, INV_Y + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, INV_X + col * 18, HOTBAR_Y));
    }
    public List<CustomDeviceDefinition> definitions() { return Collections.unmodifiableList(definitions); }
    public void receiveEntry(int index, CustomDeviceDefinition definition) {
        if (index >= 0 && index < definitions.size()) definitions.set(index, definition);
        else if (index == definitions.size() && index < CustomCraftingCatalog.MAX_ENTRIES) definitions.add(definition);
    }
    public void sendCatalog(ServerPlayer player) {
        for (int i = 0; i < definitions.size(); i++) ModNetworking.sendToPlayer(
                new CustomCraftingPackets.Entry(containerId, i, definitions.get(i).toJson()), player);
    }
    @Override public boolean stillValid(Player player) {
        return player.level().getBlockState(pos).is(vsieBlocks.CUSTOM_CRAFTING_BENCH.get())
                && player.distanceToSqr(ServerShipUtils.getBlockCenterWorld(
                ServerShipUtils.getSubLevelAtBlockPos(player.level(), pos), pos)) <= 64;
    }
    public static Map<Item, Integer> costs(CustomDeviceDefinition definition) {
        var costs = new LinkedHashMap<Item, Integer>();
        CustomCraftingCatalog.validateItems(definition);
        for (var row : definition.crafting.ingredients)
            costs.merge(BuiltInRegistries.ITEM.get(ResourceLocation.parse(row.item())), row.count(), Math::addExact);
        return costs;
    }
    public static int available(Inventory inventory, Item item) {
        // Main inventory and hotbar are the same 36 slots displayed by this menu; armor/offhand are excluded.
        int total = 0; for (ItemStack stack : inventory.items) if (stack.is(item)) total += stack.getCount();
        return total;
    }
    @Override public boolean clickMenuButton(Player player, int index) {
        if (player.level().isClientSide) return true;
        if (!(player instanceof ServerPlayer server) || player.isSpectator() || !player.isAlive()
                || !stillValid(player) || index < 0 || index >= definitions.size()) return false;
        var definition = definitions.get(index);
        // Build the result first, then aggregate duplicate rows so one stack cannot satisfy both twice.
        ItemStack output = CustomDevicePartItem.create(definition);
        Map<Item, Integer> required = costs(definition);
        for (var cost : required.entrySet()) if (available(player.getInventory(), cost.getKey()) < cost.getValue()) {
            player.displayClientMessage(Component.translatable("screen.vsie.custom_crafting.missing"), true); return false;
        }
        for (var cost : required.entrySet()) {
            int remaining = cost.getValue();
            for (ItemStack stack : player.getInventory().items) if (stack.is(cost.getKey())) {
                int used = Math.min(remaining, stack.getCount()); stack.shrink(used); remaining -= used;
                if (remaining == 0) break;
            }
        }
        // Insert explicitly: vanilla Inventory.add may discard an overflow stack for creative players.
        for (ItemStack stack : player.getInventory().items) {
            if (!ItemStack.isSameItemSameComponents(stack, output)) continue;
            int inserted = Math.min(output.getCount(), Math.max(0, stack.getMaxStackSize() - stack.getCount()));
            stack.grow(inserted); output.shrink(inserted);
            if (output.isEmpty()) break;
        }
        for (int slot = 0; slot < player.getInventory().items.size() && !output.isEmpty(); slot++) {
            if (player.getInventory().items.get(slot).isEmpty())
                player.getInventory().items.set(slot, output.split(Math.min(output.getCount(), output.getMaxStackSize())));
        }
        if (!output.isEmpty()) {
            var dropped = player.drop(output, false);
            if (dropped != null) { dropped.setNoPickUpDelay(); dropped.setTarget(player.getUUID()); }
        }
        player.getInventory().setChanged();
        broadcastChanges(); player.inventoryMenu.broadcastChanges();
        player.displayClientMessage(Component.translatable("screen.vsie.custom_crafting.complete", definition.name), true);
        return true;
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size() || !slots.get(index).hasItem()) return ItemStack.EMPTY;
        Slot slot = slots.get(index); ItemStack moving = slot.getItem(), original = moving.copy();
        if (!moveItemStackTo(moving, index < 27 ? 27 : 0, index < 27 ? 36 : 27, false)) return ItemStack.EMPTY;
        if (moving.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, moving); return original;
    }
}
