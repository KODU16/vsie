package com.kodu16.vsie.content.controlseat.server;

import com.kodu16.vsie.content.item.linker.linker;
import com.kodu16.vsie.vsie;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** One-shot placement linking, after item initialization and cancellable placement hooks have finished. */
@EventBusSubscriber(modid = vsie.ID)
public final class PlacedPeripheralAutoLink {
    private static final Map<ServerLevel, Map<BlockPos, BlockEntity>> PENDING = new LinkedHashMap<>();

    private PlacedPeripheralAutoLink() { }

    /** Shared by ordinary item placements and custom parts that install their block entity directly. */
    public static void queue(BlockEntity peripheral) {
        if (peripheral != null && peripheral.getLevel() instanceof ServerLevel level && !peripheral.isRemoved()) {
            PENDING.computeIfAbsent(level, ignored -> new LinkedHashMap<>())
                    .put(peripheral.getBlockPos().immutable(), peripheral);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel level)) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            // Multi-block items may place several independently linkable block entities.
            for (var snapshot : multi.getReplacedBlockSnapshots()) queue(level.getBlockEntity(snapshot.getPos()));
        } else {
            queue(level.getBlockEntity(event.getPos()));
        }
    }

    @SubscribeEvent
    public static void finishPlacements(ServerTickEvent.Post event) {
        var levels = PENDING.entrySet().iterator();
        while (levels.hasNext()) {
            var entry = levels.next();
            ServerLevel level = entry.getKey();
            if (level.getServer() != event.getServer()) continue;
            var placements = entry.getValue();
            levels.remove();
            for (var placement : placements.entrySet()) {
                BlockPos pos = placement.getKey();
                // Rollbacks and replacements cannot inherit the pending link of a different block entity.
                if (level.isLoaded(pos) && level.getBlockEntity(pos) == placement.getValue()) {
                    linker.autoLinkPlacedPeripheral(placement.getValue());
                }
            }
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) { PENDING.remove(event.getLevel()); }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { PENDING.clear(); }
}
