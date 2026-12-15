package io.github.rpgclasses.server;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Items of the same type that refuse to stack in the inventory but merge once dropped on the ground.
 * <p>
 * {@code ItemEntity} merging treats an empty NBT tag ({@code {}}) like "no tag" (it uses {@code hasTag()}), but
 * {@code ItemStack.isSameItemSameTags} compares {@code null} against {@code {}} as different. Some mod calls
 * {@code getOrCreateTag()} on stacks without writing anything, which leaves an empty tag behind. This turns every
 * empty tag back into {@code null} when an item is picked up and periodically in the player's inventory.
 */
public final class ItemTagNormalizer {
    private static final int INTERVAL_TICKS = 20;

    /** Sets the tag to null when it exists but is empty. Returns true if the stack was changed. */
    public static boolean normalize(ItemStack stack) {
        if (stack.isEmpty() || stack.getTag() == null || !stack.getTag().isEmpty()) return false;
        stack.setTag(null);
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onPickup(EntityItemPickupEvent event) {
        normalize(event.getItem().getItem());
    }

    @SubscribeEvent
    public void onInventoryTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        if (p.tickCount % INTERVAL_TICKS != 0) return;
        Inventory inv = p.getInventory();
        boolean changed = false;
        for (int i = 0; i < inv.getContainerSize(); i++) changed |= normalize(inv.getItem(i));
        if (changed) p.inventoryMenu.broadcastChanges();
    }
}
