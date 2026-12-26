package com.kodu16.vsie.content.misc.enemy_core;

import com.kodu16.vsie.foundation.ServerShipUtils;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.sublevel.*;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.storage.holding.GlobalSavedSubLevelPointer;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelData;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/** One persistent metadata index per ServerLevel, shared by every enemy core in that dimension. */
public final class EnemyTargetIndex extends SavedData implements SubLevelObserver {
    private static final SubLevelLoadingTicketType<Unit> TARGET_TICKET = SubLevelLoadingTicketType.create(
            ResourceLocation.fromNamespaceAndPath("vsie", "enemy_target"), Codec.unit(Unit.INSTANCE));
    private final ServerLevel level;
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();
    private final Map<UUID, Long> leases = new HashMap<>(), attempts = new HashMap<>();
    private final Set<UUID> changedDuringScan = new HashSet<>();
    private final Set<UUID> removedIds = new HashSet<>();
    private CompletableFuture<EnemyTargetArchiveReader.Result> scan;
    private boolean attached;
    private long refreshTick = Long.MIN_VALUE;

    public record Entry(UUID id, String name, Vec3 center, Vec3 forward,
                        @Nullable GlobalSavedSubLevelPointer pointer, double speed,
                        @Nullable com.kodu16.vsie.integration.spawner.SpawnerShipLabel label, boolean wreck) {
        public Entry(UUID id, String name, Vec3 center, Vec3 forward, GlobalSavedSubLevelPointer pointer) {
            this(id, name, center, forward, pointer, 0, null, false);
        }
    }

    private EnemyTargetIndex(ServerLevel level) { this.level = level; }

    /** Register before Sable restores its ticket save; old combat leases are reclaimed on server startup. */
    public static void registerLoadingTicket() { }

    public static EnemyTargetIndex get(ServerLevel level) {
        var factory = new Factory<EnemyTargetIndex>(() -> new EnemyTargetIndex(level),
                (tag, registries) -> load(level, tag), null);
        EnemyTargetIndex index = level.getDataStorage().computeIfAbsent(factory, "aeroie_enemy_targets");
        index.attach();
        index.refresh();
        return index;
    }

    public static void clearSavedLeases(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        for (var level : event.getServer().getAllLevels()) {
            var container = SubLevelContainer.getContainer(level);
            if (container != null) for (var ship : List.copyOf(container.getAllSubLevels()))
                container.removeForceLoadTicket(ship, TARGET_TICKET, Unit.INSTANCE);
        }
    }

    private void attach() {
        if (attached) return;
        var container = SubLevelContainer.getContainer(level);
        if (container == null) return;
        attached = true;
        container.addObserver(this);
        var folder = container.getHoldingChunkMap().getStorage().getFolder();
        // Only immutable metadata crosses threads; native Sable caches remain server-thread owned.
        scan = CompletableFuture.supplyAsync(() -> {
            try { return EnemyTargetArchiveReader.scan(folder); }
            catch (IOException | RuntimeException exception) { throw new java.util.concurrent.CompletionException(exception); }
        }, Util.ioPool());
    }

    private void refresh() {
        long now = level.getGameTime();
        if (refreshTick == now) return;
        refreshTick = now;
        if (scan != null && scan.isDone()) {
            try {
                var archive = scan.join();
                for (var entry : archive.entries()) if (!changedDuringScan.contains(entry.id) && !removedIds.contains(entry.id))
                    entries.put(entry.id, entry);
                if (archive.complete()) {
                    // Only a complete inventory can prove that an old SavedData contact no longer exists.
                    Set<UUID> present = new HashSet<>();
                    for (var entry : archive.entries()) present.add(entry.id);
                    var nativeContainer = SubLevelContainer.getContainer(level);
                    if (nativeContainer != null) for (var ship : nativeContainer.getAllSubLevels())
                        if (!ship.isRemoved()) present.add(ship.getUniqueId());
                    entries.keySet().removeIf(id -> !present.contains(id) && !changedDuringScan.contains(id));
                }
                setDirty();
            } catch (RuntimeException exception) {
                LogUtils.getLogger().warn("Unable to complete read-only enemy target archive index for {}", level.dimension().location(), exception);
            }
            scan = null;
            changedDuringScan.clear();
        }
        var container = SubLevelContainer.getContainer(level);
        if (container == null) return;
        // Refresh once per second per dimension, rather than sorting/scanning all ships for every core tick.
        if (now % 20 == 0 || entries.isEmpty()) for (var ship : container.getAllSubLevels()) {
            // A removed hull may remain in the native collection until its removal queue is flushed.
            if (!ship.isRemoved()) capture(ship);
        }
        var iterator = leases.entrySet().iterator();
        while (iterator.hasNext()) {
            var lease = iterator.next();
            if (now - lease.getValue() <= 40) continue;
            if (container.getSubLevel(lease.getKey()) instanceof ServerSubLevel ship)
                container.removeForceLoadTicket(ship, TARGET_TICKET, Unit.INSTANCE);
            iterator.remove();
        }
    }

    public Collection<Entry> entries() { return entries.values(); }
    public @Nullable Entry entry(UUID id) { return entries.get(id); }

    /** Load only the selected archived ship and its native dependencies, never every candidate. */
    public @Nullable ServerSubLevel resolve(UUID id) {
        if (removedIds.contains(id)) return null;
        var container = SubLevelContainer.getContainer(level);
        if (container == null) return null;
        if (container.getSubLevel(id) instanceof ServerSubLevel ship && !ship.isRemoved()) return touch(ship);
        Entry entry = entries.get(id);
        if (entry == null) return null;
        var holding = container.getHoldingChunkMap().getHoldingSubLevel(id);
        var pointer = holding == null ? entry.pointer : holding.pointer();
        if (pointer == null) return null;
        long now = level.getGameTime();
        Long last = attempts.get(id);
        if (last != null && now - last < 20) return null;
        attempts.put(id, now);
        container.getHoldingChunkMap().snatchAndLoad(pointer, id);
        if (container.getSubLevel(id) instanceof ServerSubLevel ship && !ship.isRemoved()) return touch(ship);
        // A deleted or invalid archive must not remain an immortal nearest target.
        entries.remove(id);
        removedIds.add(id);
        attempts.remove(id);
        if (scan != null) changedDuringScan.add(id);
        setDirty();
        return null;
    }

    private ServerSubLevel touch(ServerSubLevel ship) {
        Long previous = leases.put(ship.getUniqueId(), level.getGameTime());
        if (previous == null) {
            // Many cores/queued rounds may share this target; allocate its ticket and immediate snapshot only once.
            var container = SubLevelContainer.getContainer(level);
            if (container != null) container.addForceLoadTicket(ship, TARGET_TICKET, Unit.INSTANCE);
            capture(ship);
        }
        attempts.remove(ship.getUniqueId());
        return ship;
    }

    /** Refresh one ship immediately after a contact-type transition. */
    public void capture(ServerSubLevel ship) {
        if (removedIds.contains(ship.getUniqueId())) return;
        Vec3 center = ServerShipUtils.getStructureCenterWorld(ship);
        if (center == null || !finite(center)) return;
        var direction = ship.logicalPose().orientation().transform(new Vector3d(0, 0, 1));
        if (ship.latestLinearVelocity.lengthSquared() > 1e-8) direction.set(ship.latestLinearVelocity).normalize();
        Entry old = entries.get(ship.getUniqueId());
        var pointer = ship.getLastSerializationPointer();
        if (pointer == null && old != null) pointer = old.pointer;
        Entry entry = new Entry(ship.getUniqueId(), Objects.requireNonNullElse(ship.getName(), ""), center,
                new Vec3(direction.x, direction.y, direction.z), pointer,
                ship.latestLinearVelocity.isFinite() ? ship.latestLinearVelocity.length() : 0,
                com.kodu16.vsie.integration.spawner.SpawnerShipLabels.fromUserData(ship.getUserDataTag()),
                com.kodu16.vsie.foundation.EnemyWreckState.isWreck(ship.getUserDataTag()));
        if (!entry.equals(entries.put(entry.id, entry))) setDirty();
        if (scan != null) changedDuringScan.add(entry.id);
    }

    @Override public void onSubLevelRemoved(SubLevel subLevel, SubLevelRemovalReason reason) {
        if (!(subLevel instanceof ServerSubLevel ship)) return;
        if (scan != null) changedDuringScan.add(ship.getUniqueId());
        if (reason == SubLevelRemovalReason.REMOVED) {
            entries.remove(ship.getUniqueId());
            // Deletion wins against asynchronous snapshots and the next session's saved index.
            removedIds.add(ship.getUniqueId());
        }
        else if (!removedIds.contains(ship.getUniqueId())) {
            capture(ship);
            var holding = SubLevelContainer.getContainer(level).getHoldingChunkMap().getHoldingSubLevel(ship.getUniqueId());
            if (holding != null) {
                Entry entry = fromStored(holding.data(), holding.pointer());
                if (entry != null) entries.put(entry.id, entry);
            }
        }
        leases.remove(ship.getUniqueId());
        attempts.remove(ship.getUniqueId());
        setDirty();
    }

    @Override public void tick(SubLevelContainer container) { refresh(); }

    @Override public void onSubLevelAdded(SubLevel ship) {
        // An actual native add is authoritative, including an explicitly restored ship.
        if (removedIds.remove(ship.getUniqueId())) setDirty();
        if (scan != null) changedDuringScan.add(ship.getUniqueId());
    }

    static @Nullable Entry fromStored(SubLevelData data, GlobalSavedSubLevelPointer pointer) {
        var bounds = data.bounds();
        Vec3 center = new Vec3((bounds.minX + bounds.maxX) * .5, (bounds.minY + bounds.maxY) * .5,
                (bounds.minZ + bounds.maxZ) * .5);
        if (!finite(center)) return null;
        var forward = data.pose().orientation().transform(new Vector3d(0, 0, 1));
        var velocity = dev.ryanhcode.sable.util.SableNBTUtils.readVector3d(data.fullTag().getCompound("linear_velocity"));
        return new Entry(data.uuid(), data.fullTag().getString("display_name"), center,
                new Vec3(forward.x, forward.y, forward.z), pointer, velocity.isFinite() ? velocity.length() : 0,
                com.kodu16.vsie.integration.spawner.SpawnerShipLabels.fromUserData(data.fullTag().getCompound("user_data")),
                com.kodu16.vsie.foundation.EnemyWreckState.isWreck(data.fullTag().getCompound("user_data")));
    }

    private static boolean finite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }

    private static EnemyTargetIndex load(ServerLevel level, CompoundTag tag) {
        var index = new EnemyTargetIndex(level);
        for (var raw : tag.getList("Removed", Tag.TAG_COMPOUND)) {
            var removed = (CompoundTag) raw;
            if (removed.hasUUID("Id")) index.removedIds.add(removed.getUUID("Id"));
        }
        for (var raw : tag.getList("Ships", Tag.TAG_COMPOUND)) {
            var ship = (CompoundTag) raw;
            if (!ship.hasUUID("Id") || index.removedIds.contains(ship.getUUID("Id"))) continue;
            Vec3 center = new Vec3(ship.getDouble("X"), ship.getDouble("Y"), ship.getDouble("Z"));
            if (!finite(center)) continue;
            GlobalSavedSubLevelPointer pointer = ship.contains("Chunk") ? new GlobalSavedSubLevelPointer(
                    new ChunkPos(ship.getLong("Chunk")), ship.getShort("Storage"), ship.getShort("Slot")) : null;
            UUID id = ship.getUUID("Id");
            var label = ship.contains("ShipName") ? new com.kodu16.vsie.integration.spawner.SpawnerShipLabel(
                    ship.getString("ShipName"), ship.getString("ShipModel")) : null;
            index.entries.put(id, new Entry(id, ship.getString("Name"), center,
                    new Vec3(ship.getDouble("FX"), ship.getDouble("FY"), ship.getDouble("FZ")), pointer,
                    Double.isFinite(ship.getDouble("Speed")) ? Math.max(0, ship.getDouble("Speed")) : 0, label, ship.getBoolean("Wreck")));
        }
        return index;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        for (var entry : entries.values()) {
            var ship = new CompoundTag();
            ship.putUUID("Id", entry.id); ship.putString("Name", entry.name);
            ship.putDouble("X", entry.center.x); ship.putDouble("Y", entry.center.y); ship.putDouble("Z", entry.center.z);
            ship.putDouble("FX", entry.forward.x); ship.putDouble("FY", entry.forward.y); ship.putDouble("FZ", entry.forward.z);
            ship.putDouble("Speed", entry.speed);
            ship.putBoolean("Wreck", entry.wreck);
            if (entry.label != null) {
                ship.putString("ShipName", entry.label.name());
                ship.putString("ShipModel", entry.label.model());
            }
            if (entry.pointer != null) {
                ship.putLong("Chunk", entry.pointer.chunkPos().toLong());
                ship.putShort("Storage", entry.pointer.storageIndex()); ship.putShort("Slot", entry.pointer.subLevelIndex());
            }
            list.add(ship);
        }
        tag.put("Ships", list);
        var removed = new ListTag();
        for (UUID id : removedIds) {
            var item = new CompoundTag(); item.putUUID("Id", id); removed.add(item);
        }
        tag.put("Removed", removed);
        return tag;
    }
}
