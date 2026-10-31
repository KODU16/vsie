package com.kodu16.vsie.foundation.projectile;

import com.kodu16.vsie.mixin.BlockDynamicShapeAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.PalettedContainer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Owned palette copies and immutable state masks; workers never receive a level, chunk or block entity. */
final class TerrainSnapshotInput {
    private record Section(int index, PalettedContainer<BlockState> states, int requiredMask) { }
    private final int minY, height;
    private final List<Section> sections;
    private final Map<BlockState, Byte> masks;

    private TerrainSnapshotInput(int minY, int height, List<Section> sections, Map<BlockState, Byte> masks) {
        this.minY = minY;
        this.height = height;
        this.sections = List.copyOf(sections);
        this.masks = Map.copyOf(masks);
    }

    /** Called only on the server thread. Context-dependent shapes use cooperative exact capture instead. */
    static TerrainSnapshotInput copy(ServerLevel level, LevelChunk chunk, BlockGetter view,
                                     Map<BlockState, Byte> knownMasks) {
        var sections = new ArrayList<Section>();
        var masks = new IdentityHashMap<BlockState, Byte>();
        BlockPos pos = chunk.getPos().getWorldPosition();
        for (int index = 0; index < chunk.getSections().length; index++) {
            var section = chunk.getSection(index);
            if (section.hasOnlyAir()) continue;
            var states = section.getStates().copy();
            boolean[] dynamic = {false};
            int[] required = {0};
            states.getAll(state -> {
                if (((BlockDynamicShapeAccessor) state.getBlock()).aeroie$hasDynamicShape()) {
                    dynamic[0] = true;
                    return;
                }
                Byte mask = knownMasks.get(state);
                if (mask == null) {
                    // Static block states cache their collision shape; no per-voxel callback is needed.
                    int bits = state.getFluidState().isEmpty() ? 0 : 2;
                    if (!state.isAir() && (state.is(Blocks.NETHER_PORTAL) || !state.getCollisionShape(view, pos).isEmpty())) bits |= 1;
                    mask = (byte) bits;
                    knownMasks.put(state, mask);
                }
                masks.put(state, mask);
                required[0] |= mask;
            });
            if (dynamic[0]) return null;
            if (required[0] != 0) sections.add(new Section(index, states, required[0]));
        }
        return new TerrainSnapshotInput(level.getMinBuildHeight(), level.getHeight(), sections, masks);
    }

    /** Pure background computation over owned data, including uniform-fluid early exit. */
    CollisionSnapshot build() {
        long[] solid = new long[CollisionSnapshot.wordCount(height)];
        long[] fluid = new long[solid.length];
        for (Section section : sections) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            for (int y = 0; y < 16; y += 4) for (int z = 0; z < 16; z += 4) for (int x = 0; x < 16; x += 4) {
                int mask = 0;
                scan: for (int dy = 0; dy < 4; dy++) for (int dz = 0; dz < 4; dz++) for (int dx = 0; dx < 4; dx++) {
                    mask |= masks.getOrDefault(section.states.get(x + dx, y + dy, z + dz), (byte) 0);
                    if (mask == section.requiredMask) break scan;
                }
                int bit = (y >> 2) * 16 + (z >> 2) * 4 + (x >> 2);
                if ((mask & 1) != 0) solid[section.index] |= 1L << bit;
                if ((mask & 2) != 0) fluid[section.index] |= 1L << bit;
            }
        }
        return new CollisionSnapshot(minY, height, solid, fluid);
    }
}
