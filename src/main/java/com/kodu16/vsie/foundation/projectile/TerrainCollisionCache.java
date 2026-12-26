package com.kodu16.vsie.foundation.projectile;

import com.kodu16.vsie.foundation.ServerShipUtils;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLongArray;

/** Save-local terrain history. Queries never ask Minecraft to load a terrain chunk. */
public final class TerrainCollisionCache {
    public static final int MAX_RESIDENT_CHUNKS = CollisionSnapshotCache.MAX_CHUNKS;
    private static final Map<MinecraftServer, TerrainCollisionCache> CACHES = new WeakHashMap<>();
    // Coalesce off-thread block notifications without reading server-owned cache maps off-thread.
    private record DeferredChange(ServerLevel level, int x, int z) { }
    private static final Set<DeferredChange> DEFERRED_CHANGES = ConcurrentHashMap.newKeySet();
    private final CollisionSnapshotCache<Key> resident = new CollisionSnapshotCache<>();
    private final Map<Key, CompletableFuture<CollisionSnapshot>> reads = new HashMap<>();
    private final Set<Key> dirty = new LinkedHashSet<>();
    private final CoalescingWorkQueue<Key,CollisionSnapshot> writes = new CoalescingWorkQueue<>(4096);
    private boolean writeDrainScheduled;
    private final Map<Key,CaptureTask> captures = new HashMap<>();
    // Session counters are updated on the server thread and reported at most once per ten seconds.
    private long loadedEvents, memoryReuses, warmReuses, diskReads, buildsStarted, invalidations, staleBuilds, exactSteps;

    public static String diagnosticState(MinecraftServer server) {
        TerrainCollisionCache cache = CACHES.get(server);
        if (cache == null) return "not_initialized";
        return "resident=" + cache.resident.size() + " bytes=" + cache.resident.bytes()
                + " warmPending=" + cache.warming.size() + " dirty=" + cache.dirty.size()
                + " builds=" + cache.builds.size() + " exactTasks=" + cache.captures.size()
                + " unloadedPending=" + cache.unloaded.size() + " reads=" + cache.reads.size()
                + " writes=" + cache.writes.size() + " indexed=" + cache.indexed
                + " loadsTotal=" + cache.loadedEvents + " memoryReuseTotal=" + cache.memoryReuses
                + " warmReuseTotal=" + cache.warmReuses + " diskReadsTotal=" + cache.diskReads
                + " buildsTotal=" + cache.buildsStarted + " invalidationsTotal=" + cache.invalidations
                + " staleBuildsTotal=" + cache.staleBuilds + " exactStepsTotal=" + cache.exactSteps;
    }

    // One bounded worker scans owned palette copies; Minecraft objects stay on the server thread.
    private static final int MAX_BUILDS = 16;
    private final ThreadPoolExecutor builder = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(MAX_BUILDS), runnable -> {
                Thread thread = new Thread(runnable, "AeroIE terrain snapshot");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.AbortPolicy());
    private static final class Build {
        final CompletableFuture<CollisionSnapshot> future;
        boolean stale;
        Build(CompletableFuture<CollisionSnapshot> future) { this.future = future; }
    }
    private record UnloadedTerrain(ServerLevel level, LevelChunk chunk) { }
    private final Map<Key, Build> builds = new HashMap<>();
    // Unload callbacks only retain source data for the budgeted dispatcher, never scan full chunks.
    private final Map<Key, UnloadedTerrain> unloaded = new HashMap<>();
    private final Set<Key> warming = new LinkedHashSet<>();
    private final Map<BlockState, Byte> staticMasks = new IdentityHashMap<>();

    private void invalidate(Key key) {
        invalidations++;
        remember(key, null);
        reads.remove(key);
        captures.remove(key);
        warming.remove(key);
        Build build = builds.get(key);
        if (build != null) build.stale = true;
        dirty.add(key);
    }

    /** Publish only still-current background results; an edit or reload retires the older generation. */
    private void collectBuilds() {
        for (var iterator = builds.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            Build build = entry.getValue();
            if (!build.future.isDone()) continue;
            iterator.remove();
            if (build.stale) { staleBuilds++; continue; }
            try {
                remember(entry.getKey(), build.future.join());
                dirty.add(entry.getKey());
            } catch (CompletionException | CancellationException exception) {
                LogUtils.getLogger().warn("Unable to build terrain snapshot {}", entry.getKey(), exception);
                dirty.add(entry.getKey());
            }
        }
    }

    /** Existing save-local data is warmed asynchronously; only a missing snapshot needs a scan. */
    private void warmExisting() {
        int budget = 16;
        for (var iterator = warming.iterator(); iterator.hasNext() && budget > 0;) {
            Key key = iterator.next();
            if (dirty.contains(key)) { iterator.remove(); continue; }
            if (reads.containsKey(key)) continue;
            budget--;
            try {
                CollisionSnapshot snapshot = read(key);
                iterator.remove();
                if (snapshot == null) dirty.add(key);
                else { warmReuses++; unloaded.remove(key); }
            } catch (PendingRead ignored) {
                // Disk requests and admission retries are serviced by future ticks.
            }
        }
    }

    /** Use async palette scanning for static shapes, cooperative exact sampling for dynamic shapes. */
    private boolean rebuild(ServerLevel level, LevelChunk chunk, Key key, long deadline) {
        if (builds.containsKey(key)) return false;
        if (captures.containsKey(key)) return captureStep(level, chunk, key, 256, deadline);
        if (builds.size() >= MAX_BUILDS || System.nanoTime() >= deadline) return false;
        var input = TerrainSnapshotInput.copy(level, chunk, new NonLoadingView(level, chunk), staticMasks);
        if (input == null) return captureStep(level, chunk, key, 256, deadline);
        try {
            builds.put(key, new Build(CompletableFuture.supplyAsync(input::build, builder)));
            buildsStarted++;
        } catch (RejectedExecutionException ignored) {
            // Queue saturation must defer capture, never execute an expensive task on the tick thread.
        }
        return false;
    }
    // A synchronous penetration can edit thousands of cells; invalidate each chunk only once, then sample cooperatively.
    private int editBatchDepth;
    private final Set<Key> editedChunks = new HashSet<>();

    public static EditBatch batchEdits(ServerLevel level) {
        // Sable-only space impacts need no ordinary terrain cache or background filesystem scan.
        return new EditBatch(SpaceProjectileTerrain.isSpace(level) && level.getForcedChunks().isEmpty() ? null : get(level));
    }
    public static final class EditBatch implements AutoCloseable {
        private TerrainCollisionCache cache;
        private EditBatch(TerrainCollisionCache cache) {
            this.cache = cache;
            if (cache != null) cache.editBatchDepth++;
        }
        @Override public void close() {
            if (cache == null) return;
            if (--cache.editBatchDepth == 0) cache.editedChunks.clear();
            cache=null;
        }
    }
    // Only independent cache maintenance samples world state; flight never starts a whole-chunk scan.
    private static final class CaptureTask {
        final long[] cells, fluids;
        final byte[] sectionFluids;
        int next;
        CaptureTask(int height) {
            cells = new long[CollisionSnapshot.wordCount(height)];
            fluids = new long[cells.length];
            // Palette inspection is shared by all 64 coarse cells in each section.
            sectionFluids = new byte[(height + 15) / 16];
        }
    }
    // Fixed 128 KiB file-existence filter; prevents filesystem probes on the projectile tick thread.
    private final AtomicLongArray knownFiles = new AtomicLongArray(16384);
    private volatile boolean indexed;
    private static final int[] FILE_SEEDS = {0,0x9e3779b9,0x85ebca6b};
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "AeroIE collision cache IO");
        thread.setDaemon(true);
        return thread;
    });
    private final Path root;

    private record Key(String dimension, int x, int z) { }

    private TerrainCollisionCache(MinecraftServer server) {
        root = server.getWorldPath(LevelResource.ROOT).resolve("data/AeroIE_collision");
        io.execute(() -> {
            try {
                if (Files.isDirectory(root)) {
                    try (var paths = Files.walk(root)) {
                        paths.filter(path -> path.toString().endsWith(".aic"))
                                .forEach(path -> markFile(relative(path)));
                    }
                }
                indexed = true;
            } catch (IOException exception) {
                // If enumeration fails, queries still do asynchronous direct reads instead of losing existing data.
                LogUtils.getLogger().warn("Unable to index AeroIE collision files",exception);
            }
        });
    }

    public static TerrainCollisionCache get(ServerLevel level) {
        return CACHES.computeIfAbsent(level.getServer(), TerrainCollisionCache::new);
    }

    private static Key key(ServerLevel level, int x, int z) {
        return new Key(level.dimension().location().toString(), x, z);
    }

    private Path file(Key key) {
        String[] dimension = key.dimension.split(":", 2);
        return root.resolve(dimension[0]).resolve(dimension[1]).resolve(key.x + "_" + key.z + ".aic");
    }

    private String relative(Path path) { return root.relativize(path).toString().replace('\\','/'); }
    private int fileBit(String path, int seed) {
        int hash = path.hashCode() ^ seed;
        hash ^= hash >>> 16; hash *= 0x7feb352d; hash ^= hash >>> 15;
        return hash & ((16384 * 64)-1);
    }
    private void markFile(String path) {
        for (int seed : FILE_SEEDS) {
            int bit = fileBit(path,seed);
            knownFiles.getAndUpdate(bit >>> 6,value -> value | (1L << (bit & 63)));
        }
    }
    private boolean mightHaveFile(Key key) {
        if (!indexed) return true;
        String path = relative(file(key));
        for (int seed : FILE_SEEDS) {
            int bit = fileBit(path,seed);
            if ((knownFiles.get(bit >>> 6) & (1L << (bit & 63))) == 0) return false;
        }
        return true;
    }

    private void remember(Key key, CollisionSnapshot snapshot) {
        resident.put(key, snapshot);
    }

    private CollisionSnapshot read(Key key) {
        // A just-unloaded dirty chunk is still being captured; don't treat its previous bitmap as empty air.
        if (dirty.contains(key) && unloaded.containsKey(key) && resident.get(key) == null) throw PendingRead.INSTANCE;
        if (resident.contains(key)) return resident.get(key);
        // A queued write is newer than its disk file; expose those immutable bits without waiting for IO.
        CollisionSnapshot pendingWrite = writes.peek(key);
        if (pendingWrite != null) { remember(key,pendingWrite); return pendingWrite; }
        CompletableFuture<CollisionSnapshot> future = reads.get(key);
        if (future == null) {
            if (reads.size() >= 64) throw PendingRead.INSTANCE; // Bound pending decoded data as well as resident data.
            // Never-seen terrain is air; only existing cache files need an asynchronous read.
            if (!mightHaveFile(key)) {
                remember(key, null);
                return null;
            }
            diskReads++;
            future = CompletableFuture.supplyAsync(() -> {
                try {
                    if (!Files.isRegularFile(file(key))) return null;
                    if (Files.size(file(key)) > 8192) throw new IOException("Oversized collision cache");
                    return CollisionSnapshot.decode(Files.readAllBytes(file(key)));
                } catch (IOException exception) {
                    LogUtils.getLogger().warn("Unable to read AeroIE collision cache {}", file(key), exception);
                    return null;
                }
            }, io);
            reads.put(key, future);
        }
        if (!future.isDone()) throw PendingRead.INSTANCE;
        reads.remove(key);
        CollisionSnapshot snapshot = future.join(); // Completed local-file work only; never a chunk future.
        remember(key, snapshot);
        return snapshot;
    }

    /** A projectile retries on the next tick rather than blocking the server on local disk IO. */
    public static final class PendingRead extends RuntimeException {
        private static final PendingRead INSTANCE = new PendingRead();
        private PendingRead() { super(null, null, false, false); }
    }

    /** Warm the existing async cache before a native CBC tick; disk latency never advances half a collision step. */
    public void prepareCbcLine(ServerLevel level, Vec3 from, Vec3 to) {
        if (SpaceProjectileTerrain.isSpace(level)) return;
        int[] previous = {Integer.MIN_VALUE, Integer.MIN_VALUE};
        CollisionRay.trace(from.x,from.y,from.z,to.x,to.y,to.z,(x,y,z) -> {
            int cx=x>>4, cz=z>>4;
            if ((cx != previous[0] || cz != previous[1]) && y >= level.getMinBuildHeight() && y < level.getMaxBuildHeight()) {
                previous[0]=cx; previous[1]=cz;
                if (level.getChunkSource().getChunkNow(cx,cz) == null) read(key(level,cx,cz));
            }
            return false;
        });
    }

    /** Rare extra fuze rays can request cache files outside the preflight line; wait only for bounded local cache IO. */
    private CollisionSnapshot cbcSnapshot(Key key) {
        for (;;) {
            try { return read(key); }
            catch (PendingRead pending) {
                UnloadedTerrain source = unloaded.get(key);
                if (source != null && dirty.contains(key)) {
                    Build build = builds.get(key);
                    // Only rare extra CBC fuze rays may await pure local computation or exact dynamic capture.
                    if (build != null && !build.stale) return build.future.join();
                    return capture(source.level, source.chunk);
                }
                var future = reads.get(key);
                if (future != null) { future.join(); continue; }
                // Free one completed read when the shared bounded read queue is saturated.
                var iterator = reads.entrySet().iterator();
                if (!iterator.hasNext()) throw pending;
                var entry = iterator.next();
                remember(entry.getKey(),entry.getValue().join()); iterator.remove();
            }
        }
    }

    /** Coarse candidates only: already loaded terrain is always evaluated by CBC's exact native ray. */
    public BlockHitResult clipCbcUnloaded(ServerLevel level, Vec3 from, Vec3 to) {
        if (SpaceProjectileTerrain.isSpace(level)) return ProjectileFlightManager.miss(from, to);
        CollisionRay.Hit hit = CollisionRay.trace(from.x,from.y,from.z,to.x,to.y,to.z,new CollisionRay.Solid() {
            int cx=Integer.MIN_VALUE, cz=Integer.MIN_VALUE;
            CollisionSnapshot snapshot;
            @Override public boolean test(int x,int y,int z) {
                if (cx != (x>>4) || cz != (z>>4)) {
                    cx=x>>4; cz=z>>4;
                    snapshot = level.getChunkSource().getChunkNow(cx,cz) == null ? cbcSnapshot(key(level,cx,cz)) : null;
                }
                return snapshot != null && snapshot.cbcCandidateAt(x,y,z);
            }
        });
        if (hit == null) return ProjectileFlightManager.miss(from,to);
        Direction face = Direction.fromAxisAndDirection(Direction.Axis.values()[hit.axis()],
                hit.normal() > 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
        return new BlockHitResult(from.lerp(to,hit.fraction()),face,new BlockPos(hit.x(),hit.y(),hit.z()),hit.inside());
    }

    public BlockHitResult clip(ServerLevel level, Vec3 from, Vec3 to) {
        return SpaceProjectileTerrain.clip(level, from, to);
    }

    BlockHitResult clipTerrain(ServerLevel level, Vec3 from, Vec3 to) {
        return clipTerrain(level, from, to, null, false);
    }

    // Beams use the resident coarse mask, but require an exact loaded hit and never wait for disk reads.
    public BlockHitResult clipTerrain(ServerLevel level, Vec3 from, Vec3 to,
                                      net.minecraft.world.level.ClipContext beam, boolean fluids) {
        NonLoadingView view = new NonLoadingView(level);
        BlockHitResult[] refined = {null};
        String dimension = level.dimension().location().toString();
        CollisionRay.Hit hit = CollisionRay.trace(from.x, from.y, from.z, to.x, to.y, to.z, new CollisionRay.Solid() {
            int cx = Integer.MIN_VALUE, cz = Integer.MIN_VALUE;
            LevelChunk chunk;
            CollisionSnapshot snapshot;
            @Override public boolean test(int x, int y, int z) {
                // A clipped boundary can touch its neighboring chunk, which remains transparent unless designated.
                if (!SpaceProjectileTerrain.designated(level, x >> 4, z >> 4)) return false;
                if (cx != (x >> 4) || cz != (z >> 4)) {
                    cx = x >> 4; cz = z >> 4;
                    chunk = level.getChunkSource().getChunkNow(cx, cz);
                    Key key = new Key(dimension,cx,cz);
                    snapshot = chunk == null ? (beam == null ? read(key) : null) : resident.get(key);
                    // A first ray must not turn an in-progress disk warmup into a needless terrain rescan.
                    if (chunk != null && snapshot == null && !dirty.contains(key)) warming.add(key);
                }
                if (snapshot == null && chunk == null) return false;
                if (beam != null) {
                    if (chunk == null || level.isOutsideBuildHeight(y)) return false;
                    var section = chunk.getSection(level.getSectionIndex(y));
                    if (section.hasOnlyAir()) return false;
                    if (snapshot != null && !(fluids ? snapshot.cbcCandidateAt(x,y,z) : snapshot.solidAt(x,y,z))) return false;
                    // Collision shapes and waterlogged blocks can occupy only part of a cached cell.
                    BlockPos origin = new BlockPos(x,y,z);
                    for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(3,3,3))) {
                        var state = chunk.getBlockState(pos);
                        if (state.isAir()) continue;
                        var hit = beam.getBlockShape(state,view,pos).clip(from,to,pos);
                        if (fluids) {
                            var fluid = beam.getFluidShape(state.getFluidState(),view,pos).clip(from,to,pos);
                            if (fluid != null && (hit == null || from.distanceToSqr(fluid.getLocation()) < from.distanceToSqr(hit.getLocation()))) hit = fluid;
                        }
                        if (hit != null && (refined[0] == null || from.distanceToSqr(hit.getLocation()) < from.distanceToSqr(refined[0].getLocation())))
                            refined[0] = new BlockHitResult(hit.getLocation(),hit.getDirection(),pos.immutable(),hit.isInside());
                    }
                    return refined[0] != null;
                }
                if (snapshot != null && !snapshot.solidAt(x,y,z)) return false;
                // Loaded cells can contain entities in their air portion; do not collide at the coarse cell edge.
                if (chunk != null) {
                    refined[0] = refineLoadedCell(view, new BlockPos(x,y,z), from, to);
                    return refined[0] != null;
                }
                return true;
            }
        });
        if (hit == null) return ProjectileFlightManager.miss(from, to);
        if (refined[0] != null) return refined[0];
        Direction.Axis axis = Direction.Axis.values()[hit.axis()];
        Direction direction = Direction.fromAxisAndDirection(axis, hit.normal() > 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
        BlockPos block = new BlockPos(hit.x(),hit.y(),hit.z());
        return new BlockHitResult(from.lerp(to, hit.fraction()), direction, block, hit.inside());
    }

    /** Only refine the occupied 4-cube in a resident chunk; slabs/stairs still count as whole blocks. */
    private static BlockHitResult refineLoadedCell(NonLoadingView view, BlockPos origin, Vec3 from, Vec3 to) {
        BlockHitResult closest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(3,3,3))) {
            BlockState state = view.getBlockState(pos);
            if (!state.is(Blocks.NETHER_PORTAL) && state.getCollisionShape(view,pos).isEmpty()) continue;
            AABB box = new AABB(pos);
            boolean inside = box.contains(from);
            // Starting on a shared face must not hit the block behind the outgoing ray.
            double fraction = SegmentHitMath.forwardEntry(from.x,from.y,from.z,to.x,to.y,to.z,
                    box.minX,box.minY,box.minZ,box.maxX,box.maxY,box.maxZ);
            if (Double.isNaN(fraction)) continue;
            Vec3 hit = from.lerp(to,fraction);
            if (from.distanceToSqr(hit) >= distance) continue;
            distance = from.distanceToSqr(hit);
            Vec3 normal = hit.subtract(Vec3.atCenterOf(pos));
            Direction face = Direction.getNearest(normal.x, normal.y, normal.z);
            closest = new BlockHitResult(hit, face, pos.immutable(), inside);
        }
        return closest;
    }

    /** Finish an unload snapshot with the same coarse-cell sampler used by budgeted maintenance. */
    private CollisionSnapshot capture(ServerLevel level, LevelChunk chunk) {
        CaptureTask task = new CaptureTask(level.getHeight());
        NonLoadingView view = new NonLoadingView(level, chunk);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int total = (level.getHeight() + 3) / 4 * 16;
        for (int index = 0; index < total; index++) captureCell(level, chunk, task, index, view, pos);
        return new CollisionSnapshot(level.getMinBuildHeight(), level.getHeight(), task.cells, task.fluids);
    }

    /** Stop visiting a 4x4x4 cell as soon as its solid/fluid bits are known. */
    private void captureCell(ServerLevel level, LevelChunk chunk, CaptureTask task, int index,
                             NonLoadingView view, BlockPos.MutableBlockPos pos) {
        int worldY = level.getMinBuildHeight() + (index / 16) * 4;
        int sectionIndex = level.getSectionIndex(worldY);
        var section = chunk.getSection(sectionIndex);
        if (section.hasOnlyAir()) return;
        if (task.sectionFluids[sectionIndex] == 0)
            task.sectionFluids[sectionIndex] = (byte) (section.getStates().maybeHas(state -> !state.getFluidState().isEmpty()) ? 2 : 1);
        boolean checkFluid = task.sectionFluids[sectionIndex] == 2;
        int localX = (index % 4) * 4, localZ = ((index / 4) % 4) * 4;
        boolean solid = false, fluid = false;
        for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++) for (int x = 0; x < 4; x++) {
            BlockState state = section.getBlockState(localX + x, (worldY + y) & 15, localZ + z);
            if (state.isAir()) continue;
            pos.set(chunk.getPos().getMinBlockX() + localX + x, worldY + y, chunk.getPos().getMinBlockZ() + localZ + z);
            fluid |= !state.getFluidState().isEmpty();
            if (!solid) solid = state.is(Blocks.NETHER_PORTAL) || !state.getCollisionShape(view, pos).isEmpty();
            if (solid && (!checkFluid || fluid)) {
                task.cells[index >>> 6] |= 1L << (index & 63);
                if (fluid) task.fluids[index >>> 6] |= 1L << (index & 63);
                return;
            }
        }
        if (solid) task.cells[index >>> 6] |= 1L << (index & 63);
        if (fluid) task.fluids[index >>> 6] |= 1L << (index & 63);
    }

    private void save(ServerLevel level, LevelChunk chunk) {
        // Moving Sable plots are tested live, never persisted as stationary world terrain.
        if (ServerShipUtils.getSubLevelAtBlockPos(level, chunk.getPos().getWorldPosition()) != null) return;
        Key key = key(level, chunk.getPos().x, chunk.getPos().z);
        CollisionSnapshot snapshot = resident.get(key);
        if (snapshot == null || captures.containsKey(key)) snapshot = capture(level, chunk);
        reads.remove(key);
        remember(key, snapshot);
        captures.remove(key);
        markFile(relative(file(key)));
        if (!writes.offer(key,snapshot)) {
            // Saturated disk IO must not stall gameplay; keep this key dirty for the next independent pass.
            dirty.add(key); return;
        }
        dirty.remove(key);
        scheduleWrites();
    }

    private synchronized void scheduleWrites() {
        if (writeDrainScheduled) return;
        writeDrainScheduled = true;
        io.execute(() -> {
            // Bounded batches let asynchronous collision reads interleave with ongoing persistence.
            for (int count=0;count<32;count++) {
                var entry = writes.poll();
                if (entry == null) break;
                write(entry.getKey(),entry.getValue());
            }
            synchronized (this) { writeDrainScheduled = false; if (writes.size() > 0 && !io.isShutdown()) scheduleWrites(); }
        });
    }

    private void write(Key key, CollisionSnapshot snapshot) {
            try {
                Path target = file(key);
                Files.createDirectories(target.getParent());
                Path temporary = Files.createTempFile(target.getParent(),"collision-",".tmp");
                Files.write(temporary, snapshot.encode());
                try { Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
                catch (AtomicMoveNotSupportedException ignored) { Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING); }
            } catch (IOException exception) {
                LogUtils.getLogger().error("Unable to save AeroIE collision cache {}", file(key), exception);
            }
    }

    /** Main-thread cooperative task: collision shapes may contain arbitrary mod world callbacks. */
    private boolean captureStep(ServerLevel level, LevelChunk chunk, Key key, int budget, long deadline) {
        exactSteps++;
        CaptureTask task = captures.computeIfAbsent(key, ignored -> new CaptureTask(level.getHeight()));
        int total = (level.getHeight() + 3) / 4 * 16;
        NonLoadingView view = new NonLoadingView(level, chunk);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        while (budget-- > 0 && task.next < total && System.nanoTime() < deadline)
            captureCell(level, chunk, task, task.next++, view, pos);
        if (task.next < total) return false;
        remember(key, new CollisionSnapshot(level.getMinBuildHeight(), level.getHeight(), task.cells, task.fluids));
        captures.remove(key);
        return true;
    }

    public static void changed(ServerLevel level, BlockPos pos) {
        if (!level.getServer().isSameThread()) {
            // World-generation edits enqueue at most one invalidation per chunk, never one task per block.
            DeferredChange change = new DeferredChange(level, pos.getX() >> 4, pos.getZ() >> 4);
            if (DEFERRED_CHANGES.add(change)) level.getServer().execute(() -> {
                DEFERRED_CHANGES.remove(change);
                changed(level, new BlockPos(change.x << 4, level.getMinBuildHeight(), change.z << 4));
            });
            return;
        }
        if (!SpaceProjectileTerrain.designated(level, pos.getX() >> 4, pos.getZ() >> 4)) return;
        if (ServerShipUtils.getSubLevelAtBlockPos(level, pos) != null) return;
        TerrainCollisionCache cache = get(level);
        Key key = key(level, pos.getX() >> 4, pos.getZ() >> 4);
        if (cache.editBatchDepth > 0 && !cache.editedChunks.add(key)) return;
        // Loaded rays refine live blocks while a new generation is queued; obsolete workers cannot restore old bits.
        cache.invalidate(key);
    }

    public static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
            if (!level.getServer().isSameThread()) {
                level.getServer().execute(() -> onChunkLoad(event));
                return;
            }
            if (!SpaceProjectileTerrain.designated(level, chunk.getPos().x, chunk.getPos().z)) return;
            if (ServerShipUtils.getSubLevelAtBlockPos(level, chunk.getPos().getWorldPosition()) != null) return;
            TerrainCollisionCache cache = get(level);
            Key key = key(level, chunk.getPos().x, chunk.getPos().z);
            cache.loadedEvents++;
            cache.unloaded.remove(key);
            Build build = cache.builds.get(key);
            if (build != null) build.stale = true;
            if (cache.dirty.contains(key)) {
                cache.invalidate(key);
                return;
            }
            // Entering a dimension is not a terrain edit: reuse memory or warm the existing save-local file.
            if (cache.resident.get(key) == null) cache.warming.add(key);
            else cache.memoryReuses++;
        }
    }

    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
            if (!SpaceProjectileTerrain.designated(level, chunk.getPos().x, chunk.getPos().z)) return;
            TerrainCollisionCache cache = get(level);
            Key key = key(level, chunk.getPos().x, chunk.getPos().z);
            if (!cache.dirty.contains(key) && !cache.warming.contains(key)) return;
            if (ServerShipUtils.getSubLevelAtBlockPos(level, chunk.getPos().getWorldPosition()) != null) return;
            // Ordinary dimension changes defer capture to the bounded dispatcher instead of scanning in unload callbacks.
            if (cache.unloaded.size() < MAX_RESIDENT_CHUNKS || cache.unloaded.containsKey(key))
                cache.unloaded.put(key, new UnloadedTerrain(level, chunk));
            else cache.save(level, chunk); // Preserve terrain history if an exceptional unload backlog reaches its hard cap.
        }
    }

    public static void onTick(ServerTickEvent.Post event) {
        long performanceStart = com.kodu16.vsie.foundation.ServerPerformanceDiagnostics.start();
        try {
            maintainTick(event);
        } finally {
            com.kodu16.vsie.foundation.ServerPerformanceDiagnostics.record(event.getServer(), "terrain_cache", performanceStart);
        }
    }

    private static void maintainTick(ServerTickEvent.Post event) {
        TerrainCollisionCache cache = CACHES.get(event.getServer());
        if (cache == null) return;
        cache.collectBuilds();
        // Reap completed reads even if their requesting projectile expired while IO was pending.
        for (var iterator = cache.reads.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            if (entry.getValue().isDone()) {
                if (!cache.dirty.contains(entry.getKey())) cache.remember(entry.getKey(), entry.getValue().join());
                iterator.remove();
            }
        }
        cache.warmExisting();
        // Existing snapshots never enter this queue; only missing or genuinely edited chunks need capture.
        int remaining = 2;
        long deadline = System.nanoTime() + 2_000_000;
        for (var iterator = cache.dirty.iterator(); iterator.hasNext();) {
            if (remaining-- <= 0 || System.nanoTime() >= deadline) break;
            Key key = iterator.next();
            for (ServerLevel level : event.getServer().getAllLevels()) {
                if (!level.dimension().location().toString().equals(key.dimension)) continue;
                LevelChunk chunk = level.getChunkSource().getChunkNow(key.x, key.z);
                if (chunk != null) {
                    if (ServerShipUtils.getSubLevelAtBlockPos(level,chunk.getPos().getWorldPosition()) != null) {
                        cache.captures.remove(key); iterator.remove(); break;
                    }
                    if ((!cache.captures.containsKey(key) && cache.resident.get(key) != null) || cache.rebuild(level,chunk,key,deadline)) {
                        CollisionSnapshot snapshot = cache.resident.get(key);
                        if (snapshot != null && cache.writes.offer(key,snapshot)) {
                            cache.markFile(cache.relative(cache.file(key))); iterator.remove(); cache.unloaded.remove(key); cache.scheduleWrites();
                        }
                    }
                } else {
                    UnloadedTerrain source = cache.unloaded.get(key);
                    if (source != null && cache.resident.get(key) == null) {
                        cache.rebuild(source.level, source.chunk, key, deadline);
                        break;
                    }
                    CollisionSnapshot snapshot = cache.resident.get(key);
                    if (snapshot == null || cache.writes.offer(key,snapshot)) {
                        iterator.remove(); cache.unloaded.remove(key); cache.captures.remove(key); cache.scheduleWrites();
                    }
                }
                break;
            }
        }
    }

    public static void onStopping(ServerStoppingEvent event) {
        TerrainCollisionCache cache = CACHES.get(event.getServer());
        if (cache == null) return;
        // Final exact flush wins over in-flight background generations.
        for (Build build : cache.builds.values()) build.stale = true;
        // Finish warmups that were unloaded before their first asynchronous disk read completed.
        cache.dirty.addAll(cache.unloaded.keySet());
        cache.dirty.addAll(cache.warming);
        // Flush remaining dirty loaded chunks before Minecraft closes its chunk sources.
        for (Key key : cache.dirty.toArray(Key[]::new)) {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                if (!level.dimension().location().toString().equals(key.dimension)) continue;
                LevelChunk chunk = level.getChunkSource().getChunkNow(key.x, key.z);
                if (chunk == null && cache.unloaded.containsKey(key)) chunk = cache.unloaded.get(key).chunk;
                if (chunk != null) {
                    cache.save(level, chunk);
                    if (cache.dirty.contains(key)) {
                        // Only server shutdown may await a full persistence queue; gameplay never backpressures IO.
                        try {
                            cache.io.submit(() -> { for (var entry = cache.writes.poll(); entry != null; entry = cache.writes.poll()) cache.write(entry.getKey(),entry.getValue()); }).get();
                            cache.save(level,chunk);
                        } catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
                        catch (ExecutionException exception) { LogUtils.getLogger().error("Unable to flush collision cache",exception); }
                    }
                }
            }
        }
    }

    public static void onStopped(ServerStoppedEvent event) {
        DEFERRED_CHANGES.removeIf(change -> change.level.getServer() == event.getServer());
        TerrainCollisionCache cache = CACHES.remove(event.getServer());
        if (cache == null) return;
        cache.builder.shutdownNow();
        cache.unloaded.clear();
        cache.warming.clear();
        // Shutdown is allowed to await persistence, but ordinary flight/unload never waits for IO slots.
        synchronized (cache) {
            cache.io.execute(() -> { for (var entry = cache.writes.poll(); entry != null; entry = cache.writes.poll()) cache.write(entry.getKey(),entry.getValue()); });
            cache.io.shutdown();
        }
        try { if (!cache.io.awaitTermination(30, TimeUnit.SECONDS)) LogUtils.getLogger().error("Collision cache IO did not finish before shutdown"); }
        catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
    }

    private record NonLoadingView(ServerLevel level, LevelChunk retained) implements BlockGetter {
        private NonLoadingView(ServerLevel level) { this(level, null); }
        private LevelChunk chunk(BlockPos pos) {
            if (retained != null && retained.getPos().x == (pos.getX() >> 4) && retained.getPos().z == (pos.getZ() >> 4)) return retained;
            return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        }
        @Override public BlockState getBlockState(BlockPos pos) {
            LevelChunk chunk = chunk(pos);
            return chunk == null ? Blocks.AIR.defaultBlockState() : chunk.getBlockState(pos);
        }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public BlockEntity getBlockEntity(BlockPos pos) {
            LevelChunk chunk = chunk(pos);
            return chunk == null ? null : chunk.getBlockEntities().get(pos);
        }
        @Override public int getHeight() { return level.getHeight(); }
        @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
    }
}
