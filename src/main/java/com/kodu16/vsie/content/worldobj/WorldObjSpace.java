package com.kodu16.vsie.content.worldobj;

import dev.ryanhcode.sable.Sable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Ship plot coordinates are storage coordinates; distance checks must use the logical world pose. */
public final class WorldObjSpace {
    private WorldObjSpace() { }
    public static UUID id(Level level, BlockPos pos) {
        var ship = Sable.HELPER.getContaining(level, pos);
        return ship == null ? null : ship.getUniqueId();
    }
    public static Vec3 worldCenter(Level level, BlockPos pos) {
        var ship = Sable.HELPER.getContaining(level, pos);
        Vec3 local = Vec3.atCenterOf(pos);
        return ship == null ? local : ship.logicalPose().transformPosition(local);
    }
    public static boolean loaded(Level level, BlockPos pos) {
        var ship = Sable.HELPER.getContaining(level, pos);
        if (ship == null) return level.hasChunkAt(pos);
        // Read loaded plot chunks directly rather than accidentally requesting main-world chunks.
        ChunkPos min = ship.getPlot().getChunkMin();
        return ship.getPlot().getChunk(new ChunkPos((pos.getX() >> 4) - min.x, (pos.getZ() >> 4) - min.z)) != null;
    }
}
