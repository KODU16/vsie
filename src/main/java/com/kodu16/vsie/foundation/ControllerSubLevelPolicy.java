package com.kodu16.vsie.foundation;

import com.kodu16.vsie.content.controlseat.AbstractControlSeatBlockEntity;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Unit;

/** Shared loading/visibility policy for occupied and empty seats and autonomous cores. */
public final class ControllerSubLevelPolicy {
    private static final Map<SubLevel, Presence> PRESENCE = new WeakHashMap<>();

    private ControllerSubLevelPolicy() { }

    public static synchronized boolean hasController(SubLevel subLevel) {
        if (subLevel == null || subLevel.isRemoved()) return false;
        long tick = subLevel.getLevel().getGameTime();
        Presence cached = PRESENCE.get(subLevel);
        if (cached != null && cached.tick() == tick) return cached.present();
        // Inspect only already loaded plot block entities; never load surrounding world chunks.
        boolean present = false;
        for (var holder : subLevel.getPlot().getLoadedChunks()) {
            var chunk = holder.getChunk();
            if (chunk == null) continue;
            for (var blockEntity : chunk.getBlockEntities().values()) {
                if (!blockEntity.isRemoved() && blockEntity instanceof AbstractControlSeatBlockEntity) {
                    present = true;
                    break;
                }
            }
            if (present) break;
        }
        PRESENCE.put(subLevel, new Presence(tick, present));
        return present;
    }

    public static void ensureForceLoaded(ServerSubLevel subLevel) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(subLevel.getLevel());
        if (container != null && !subLevel.isRemoved()) {
            // Sable deduplicates this persistent command ticket; restore it even if another ticket exists.
            container.addForceLoadTicket(subLevel, SubLevelLoadingTicketType.COMMAND_FORCED, Unit.INSTANCE);
        }
    }

    private record Presence(long tick, boolean present) { }
}
