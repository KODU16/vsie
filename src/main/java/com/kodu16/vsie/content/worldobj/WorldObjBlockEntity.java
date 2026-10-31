package com.kodu16.vsie.content.worldobj;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Syncs only a save-local asset reference and transform, never large mesh bytes in chunk NBT. */
public final class WorldObjBlockEntity extends BlockEntity {
    private UUID assetId;
    private WorldObjTransform transform = WorldObjTransform.identity();
    private int width = 1, height = 1, depth = 1;
    private BlockPos sourceOffset = BlockPos.ZERO;
    public BlockPos sourceOffset() { return sourceOffset; }
    public BlockPos sourceOrigin() { return worldPosition.offset(sourceOffset); }

    @Override public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide) ClientAccess.track(this);
    }

    @Override public void setRemoved() {
        if (level != null && level.isClientSide) ClientAccess.untrack(this);
        super.setRemoved();
    }

    /** Keep client mesh indexing out of dedicated-server class initialization. */
    @net.neoforged.api.distmarker.OnlyIn(net.neoforged.api.distmarker.Dist.CLIENT)
    private static final class ClientAccess {
        static void track(WorldObjBlockEntity block) { com.kodu16.vsie.content.aeroie_custom.client.WorldObjClient.track(block); }
        static void untrack(WorldObjBlockEntity block) { com.kodu16.vsie.content.aeroie_custom.client.WorldObjClient.untrack(block); }
    }
    private final List<WorldObjBone> bones = new ArrayList<>();
    public List<WorldObjBone> bones() { return List.copyOf(bones); }

    public WorldObjBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    public UUID assetId() { return assetId; }
    public WorldObjTransform transform() { return transform; }
    public int width() { return width; }
    public int height() { return height; }
    public int depth() { return depth; }

    public void initialize(UUID id, int w, int h, int d) {
        initialize(id, w, h, d, BlockPos.ZERO);
    }

    /** An independently chosen anchor changes the reference point, not the model's world placement. */
    public void initialize(UUID id, int w, int h, int d, BlockPos offset) {
        assetId = id; width = w; height = h; depth = d;
        sourceOffset = offset.immutable();
        transform = WorldObjCreationPolicy.initialTransform(w, h, d, offset.getX(), offset.getY(), offset.getZ());
        bones.clear(); bones.add(new WorldObjBone(id, id, "structure", transform, new float[]{0, 0, 0, w, h, d}));
        changed();
    }

    public void setTransform(WorldObjTransform value) { transform = WorldObjTransform.from(value.values()); changed(); }

    /** Mirror copies own independent assets and retain the flat, individually editable bone layout. */
    public void initializeMirror(UUID id, int w, int h, int d, BlockPos offset, java.util.List<WorldObjBone> copies) {
        assetId = id; width = w; height = h; depth = d; sourceOffset = offset.immutable();
        bones.clear(); bones.addAll(copies); transform = bones.getFirst().transform(); changed();
    }
    public void previewTransform(WorldObjTransform value) { transform = value; }

    public void setBoneTransform(UUID id, WorldObjTransform value, boolean preview) {
        for (int i = 0; i < bones.size(); i++) if (bones.get(i).id().equals(id)) {
            bones.set(i, bones.get(i).transformed(WorldObjTransform.from(value.values())));
            if (!preview) changed(); return;
        }
    }
    public void addBone(WorldObjBone bone) {
        if (bones.size() >= 32 || bones.stream().anyMatch(b -> b.id().equals(bone.id()))) throw new IllegalArgumentException("Bone limit reached");
        bones.add(bone); changed();
    }
    public void removeBone(UUID id) {
        if (bones.size() <= 1) throw new IllegalArgumentException("Keep at least one mesh bone");
        bones.removeIf(b -> b.id().equals(id)); changed();
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (assetId != null) tag.putUUID("Asset", assetId);
        tag.putInt("Width", width); tag.putInt("Height", height); tag.putInt("Depth", depth);
        tag.putLong("SourceOffset", sourceOffset.asLong());
        float[] values = transform.values();
        for (int i = 0; i < values.length; i++) tag.putFloat("Transform" + i, values[i]);
        ListTag list = new ListTag(); bones.forEach(b -> list.add(b.save())); tag.put("Bones", list);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        assetId = tag.hasUUID("Asset") ? tag.getUUID("Asset") : null;
        width = Math.clamp(tag.getInt("Width"), 1, 64);
        height = Math.clamp(tag.getInt("Height"), 1, 64);
        depth = Math.clamp(tag.getInt("Depth"), 1, 64);
        sourceOffset = BlockPos.of(tag.getLong("SourceOffset"));
        float[] values = new float[12];
        for (int i = 0; i < values.length; i++) values[i] = tag.getFloat("Transform" + i);
        try { transform = WorldObjTransform.from(values); }
        catch (IllegalArgumentException ignored) { transform = WorldObjTransform.identity(); }
        bones.clear();
        for (Tag value : tag.getList("Bones", Tag.TAG_COMPOUND)) {
            if (bones.size() >= 32) break;
            try { bones.add(WorldObjBone.load((CompoundTag) value)); }
            catch (IllegalArgumentException ignored) { /* A malformed saved bone is not rendered. */ }
        }
        if (bones.isEmpty() && assetId != null) bones.add(new WorldObjBone(assetId, assetId, "structure", transform,
                new float[]{0, 0, 0, width, height, depth}));
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    public AABB renderBounds() {
        // Include transformed geometry, even when it extends far outside the one-block anchor.
        Vector3f min = new Vector3f(Float.POSITIVE_INFINITY), max = new Vector3f(Float.NEGATIVE_INFINITY);
        for (WorldObjBone bone : bones) for (int i = 0; i < 8; i++) {
            var matrix = bone.transform().matrix(); float[] b = bone.bounds();
            Vector3f corner = matrix.transformPosition(new Vector3f((i & 1) == 0 ? b[0] : b[3],
                    (i & 2) == 0 ? b[1] : b[4], (i & 4) == 0 ? b[2] : b[5]));
            min.min(corner); max.max(corner);
        }
        if (bones.isEmpty()) return new AABB(worldPosition);
        return new AABB(min.x + worldPosition.getX(), min.y + worldPosition.getY(), min.z + worldPosition.getZ(),
                max.x + worldPosition.getX(), max.y + worldPosition.getY(), max.z + worldPosition.getZ()).inflate(1);
    }
}
