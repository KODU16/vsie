package com.kodu16.vsie.content.worldobj;

import com.kodu16.vsie.registries.vsieBlocks;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.equipment.symmetryWand.SymmetryWandItem;
import com.simibubi.create.infrastructure.config.AllConfigs;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import java.io.IOException;
import java.util.*;

/** Server-only, atomic mirror copying; every new anchor owns separately deletable save assets. */
public final class WorldObjSymmetryService {
    private WorldObjSymmetryService() { }
    private record Plan(BlockPos pos, UUID primary, List<WorldObjBone> bones, float[] region,
                        Map<UUID, WorldObjSavedData.Entry> assets) { }

    public static void copy(ServerPlayer player, WorldObjBlockEntity source) {
        ServerLevel level = player.serverLevel();
        List<Plan> plans = new ArrayList<>();
        List<BlockSnapshot> snapshots = new ArrayList<>();
        Map<ItemStack, Boolean> enabled = new IdentityHashMap<>();
        WorldObjSavedData data = WorldObjSavedData.get(level);
        boolean committed = false;
        try {
            if (!player.mayBuild() || source.getLevel() != level || source.isRemoved()
                    || !WorldObjSpace.loaded(level, source.getBlockPos())
                    || player.position().distanceToSqr(WorldObjSpace.worldCenter(level, source.getBlockPos())) > 64 * 64)
                throw new IOException("Cannot mirror this structure");
            var space = WorldObjSpace.id(level, source.getBlockPos());
            Set<BlockPos> targets = new HashSet<>();
            int range = AllConfigs.server().equipment.maxSymmetryWandRange.get();
            long budget = 0;
            for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
                ItemStack wand = player.getInventory().getItem(slot);
                if (!AllItems.WAND_OF_SYMMETRY.isIn(wand) || !SymmetryWandItem.isEnabled(wand)) continue;
                var mirror = SymmetryWandItem.getMirror(wand);
                if (!mirror.enable || mirror.getPosition().distanceTo(Vec3.atLowerCornerOf(source.getBlockPos())) > range
                        || !Objects.equals(space, WorldObjSpace.id(level, BlockPos.containing(mirror.getPosition())))) continue;
                BlockPos center = BlockPos.containing(mirror.getPosition());
                var delta = source.getBlockPos().subtract(center);
                var createTargets = mirror.process(source.getBlockPos(), source.getBlockState()).keySet();
                for (var op : WorldObjSymmetry.operations(mirror.typeName(), mirror.getOrientationIndex())) {
                    var reflected = op.vector(new org.joml.Vector3f(delta.getX(), delta.getY(), delta.getZ()));
                    BlockPos target = center.offset(Math.round(reflected.x), Math.round(reflected.y), Math.round(reflected.z));
                    if (target.equals(source.getBlockPos()) || !createTargets.contains(target) || !targets.add(target)) continue;
                    validate(player, source, target);
                    Plan plan = prepare(source, target, op, data);
                    for (var asset : plan.assets.values()) budget += asset.bundle().length;
                    if (budget > 128L * 1024 * 1024) throw new IOException("Mirror copies exceed the 128 MiB transaction budget");
                    plans.add(plan);
                }
            }
            if (plans.isEmpty()) throw new IOException("No enabled hotbar symmetry wand in range, or all mirror anchors coincide with the source");
            // Create listens to place events too: suppress its ordinary block cloning only during this transaction.
            for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
                ItemStack wand = player.getInventory().getItem(slot);
                if (AllItems.WAND_OF_SYMMETRY.isIn(wand)) {
                    enabled.put(wand, wand.get(AllDataComponents.SYMMETRY_WAND_ENABLE));
                    wand.set(AllDataComponents.SYMMETRY_WAND_ENABLE, false);
                }
            }
            for (Plan plan : plans) {
                validate(player, source, plan.pos);
                snapshots.add(BlockSnapshot.create(level.dimension(), level, plan.pos));
                plan.assets.forEach(data::put);
                if (!level.setBlock(plan.pos, vsieBlocks.WORLD_OBJ_BLOCK.getDefaultState(), 18)
                        || !(level.getBlockEntity(plan.pos) instanceof WorldObjBlockEntity block))
                    throw new IOException("Could not place mirrored anchor");
                float[] r = plan.region;
                block.initializeMirror(plan.primary, (int)r[3], (int)r[4], (int)r[5], new BlockPos((int)r[0], (int)r[1], (int)r[2]), plan.bones);
                if (EventHooks.onBlockPlace(player, snapshots.getLast(), net.minecraft.core.Direction.UP))
                    throw new IOException("Block protection denied the mirrored anchor");
            }
            for (Plan plan : plans) {
                level.updateNeighborsAt(plan.pos, level.getBlockState(plan.pos).getBlock());
                if (!(level.getBlockEntity(plan.pos) instanceof WorldObjBlockEntity block) || !plan.primary.equals(block.assetId()))
                    throw new IOException("Mirrored anchor was removed during placement");
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket(level, plan.pos));
                player.connection.send(block.getUpdatePacket());
            }
            committed = true;
            player.getCooldowns().addCooldown(com.kodu16.vsie.registries.vsieItems.WORLD_OBJ_TOOL.get(), 10);
            player.displayClientMessage(Component.translatable("message.vsie.world_obj.mirrored", plans.size()), true);
        } catch (IOException | RuntimeException e) {
            player.displayClientMessage(Component.translatable("message.vsie.world_obj.failed", e.getMessage()), false);
        } finally {
            if (!committed) {
                // Targets were preflighted as air; removing a partial copy purges only its new UUIDs.
                for (int i = snapshots.size() - 1; i >= 0; i--) snapshots.get(i).restore(18);
                for (Plan plan : plans) plan.assets.keySet().forEach(data::remove);
            }
            enabled.forEach((wand, value) -> {
                if (value == null) wand.remove(AllDataComponents.SYMMETRY_WAND_ENABLE);
                else wand.set(AllDataComponents.SYMMETRY_WAND_ENABLE, value);
            });
        }
    }

    private static void validate(ServerPlayer player, WorldObjBlockEntity source, BlockPos pos) throws IOException {
        ServerLevel level = player.serverLevel();
        BlockPos physical = BlockPos.containing(WorldObjSpace.worldCenter(level, pos));
        if (!WorldObjSpace.loaded(level, pos) || level.isOutsideBuildHeight(pos)
                || !Objects.equals(WorldObjSpace.id(level, source.getBlockPos()), WorldObjSpace.id(level, pos))
                || !level.getBlockState(pos).isAir() || level.getBlockEntity(pos) != null
                || !level.mayInteract(player, pos) || !level.mayInteract(player, physical)
                || !level.getWorldBorder().isWithinBounds(physical))
            throw new IOException("Mirrored anchor must be accessible, loaded air in the same world/ship");
    }

    private static Plan prepare(WorldObjBlockEntity source, BlockPos target, WorldObjSymmetry.Operation op, WorldObjSavedData data) throws IOException {
        Map<UUID, UUID> remap = new HashMap<>();
        Map<UUID, WorldObjAsset> meshes = new HashMap<>();
        Map<UUID, WorldObjSavedData.Entry> assets = new HashMap<>();
        Set<UUID> originals = new HashSet<>(); originals.add(source.assetId());
        source.bones().forEach(b -> originals.add(b.asset()));
        for (UUID original : originals) {
            var entry = data.entry(original);
            if (entry == null) throw new IOException("Source structure asset is missing");
            UUID id = UUID.randomUUID(); remap.put(original, id);
            var mesh = WorldObjSymmetry.asset(WorldObjAsset.decode(entry.bundle()), op);
            byte[] bundle = mesh.encode(); WorldObjAsset.decode(bundle);
            meshes.put(original, mesh); assets.put(id, new WorldObjSavedData.Entry(bundle));
        }
        List<WorldObjBone> bones = new ArrayList<>();
        for (WorldObjBone bone : source.bones()) bones.add(new WorldObjBone(UUID.randomUUID(), remap.get(bone.asset()), bone.name(),
                WorldObjSymmetry.transform(bone.transform(), op), meshes.get(bone.asset()).bounds()));
        var offset = source.sourceOffset();
        return new Plan(target, remap.get(source.assetId()), bones, WorldObjSymmetry.region(offset.getX(), offset.getY(), offset.getZ(),
                source.width(), source.height(), source.depth(), op), assets);
    }
}
