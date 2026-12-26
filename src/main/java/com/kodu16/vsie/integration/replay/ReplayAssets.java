package com.kodu16.vsie.integration.replay;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceStorage;
import com.kodu16.vsie.content.aeroie_custom.CustomFxResources;
import com.kodu16.vsie.content.aeroie_custom.client.CustomDeviceAssetCache;
import com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryArchive;
import com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryMirror;
import com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryPackets;
import com.kodu16.vsie.content.worldobj.WorldObjAsset;
import com.kodu16.vsie.content.worldobj.WorldObjPackets;
import com.kodu16.vsie.content.worldobj.WorldObjTransfer;
import com.kodu16.vsie.integration.blueprint.BlueprintAssetBundle;
import com.kodu16.vsie.integration.blueprint.BlueprintAssetPackets;
import com.kodu16.vsie.integration.blueprint.BlueprintAssetsClient;
import com.kodu16.vsie.vsie;
import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.io.*;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Keeps AeroIE replay resources independent of the live server connection and replay timeline seeks. */
@EventBusSubscriber(modid = vsie.ID, value = Dist.CLIENT)
public final class ReplayAssets {
    private static final String LIBRARY = "aeroie/library.zip";
    private static final String WORLD_OBJ = "aeroie/world_obj/";
    private static final long ASSET_BUDGET = 128L * 1024 * 1024;
    private static final int PLAY_CUSTOM_PAYLOAD_1_21_1 = 0x19;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "AeroIE replay asset IO");
        thread.setDaemon(true);
        return thread;
    });
    private static final ReplayApi API = ReplayApi.find();
    private static volatile Playback playback;
    private static Recording recording;

    private ReplayAssets() { }

    private static final class Recording {
        final Object file;
        final Set<UUID> saved = new HashSet<>();
        long bytes;
        boolean libraryScheduled;
        Path serverPack;

        Recording(Object file) { this.file = file; }
    }

    private static final class Playback {
        final Object file;
        final Map<UUID, byte[]> structures = new ConcurrentHashMap<>();
        final Map<String, byte[]> blueprints = new ConcurrentHashMap<>();
        long retainedBytes;
        final Set<UUID> attempted = new HashSet<>();
        volatile Path root, pack;
        boolean mounted;

        Playback(Object file) { this.file = file; }

        // Only the replay IO worker adds bundles. Limit retained compressed data across both asset types.
        <K> void retain(Map<K, byte[]> assets, K key, byte[] bytes) {
            if (!assets.containsKey(key) && retainedBytes + bytes.length <= ASSET_BUDGET) {
                assets.put(key, bytes);
                retainedBytes += bytes.length;
            }
        }
    }

    public static boolean active() { return playback != null; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (API == null) return;
        Object replay = API.playbackFile();
        Playback old = playback;
        if (old == null ? replay != null : old.file != replay) {
            if (old != null && old.pack != null && old.pack.equals(ServerLibraryMirror.pack())) {
                ServerLibraryMirror.clear();
                CustomDeviceAssetCache.invalidateMeshes();
                Minecraft.getInstance().reloadResourcePacks();
            }
            playback = replay == null ? null : new Playback(replay);
            Playback current = playback;
            if (current != null) IO.execute(() -> load(current));
        }

        Playback current = playback;
        if (current != null) {
            // Seeking can replace the embedded connection and clear ordinary session caches.
            if (current.root != null && (!current.mounted || (current.pack != null
                    && !current.pack.equals(ServerLibraryMirror.pack())))) {
                ServerLibraryMirror.activate(current.root, current.pack);
                BlueprintAssetsClient.reset();
                current.mounted = true;
                CustomDeviceAssetCache.invalidateMeshes();
                CustomDeviceAssetCache.invalidateBlueprintMaterials();
                if (current.pack != null) Minecraft.getInstance().reloadResourcePacks();
            }
            recording = null;
            return;
        }

        Object file = API.recordingFile();
        if (recording == null ? file != null : recording.file != file) {
            recording = file == null ? null : new Recording(file);
        }
        Recording target = recording;
        if (target == null || Minecraft.getInstance().level == null) return;
        Path serverPack = ServerLibraryMirror.pack();
        if (!target.libraryScheduled || !Objects.equals(target.serverPack, serverPack)) {
            target.libraryScheduled = true;
            target.serverPack = serverPack;
            Path devices = CustomDeviceStorage.root();
            Path fx = CustomFxResources.root();
            IO.execute(() -> saveLibrary(target, serverPack, devices, fx));
        }
    }

    public static void recordStructure(UUID id, byte[] bundle) {
        Recording target = recording;
        if (target == null || bundle == null || target.bytes + bundle.length > ASSET_BUDGET || !target.saved.add(id)) return;
        target.bytes += bundle.length;
        IO.execute(() -> {
            try {
                synchronized (target.file) {
                    if (API.recordingFile() != target.file) return;
                    try (OutputStream out = API.write(target.file, WORLD_OBJ + id + ".bin")) { out.write(bundle); }
                }
            } catch (IOException error) {
                LogUtils.getLogger().warn("Cannot write AeroIE structure to the recording", error);
            }
        });
    }

    public static byte[] structure(UUID id) {
        Playback current = playback;
        if (current == null) return null;
        byte[] bundle = current.structures.get(id);
        if (bundle != null || !current.attempted.add(id)) return bundle;
        // Sidecar assets are loaded on demand, keeping large replays out of the render thread's heap.
        IO.execute(() -> {
            try (InputStream in = API.open(current.file, WORLD_OBJ + id + ".bin")) {
                if (in == null || playback != current) return;
                byte[] bytes = in.readNBytes(WorldObjAsset.MAX_BYTES + 1);
                if (bytes.length > 0 && bytes.length <= WorldObjAsset.MAX_BYTES) current.retain(current.structures, id, bytes);
            } catch (IOException error) {
                if (playback == current) LogUtils.getLogger().warn("Cannot read AeroIE replay structure {}", id, error);
            }
        });
        return null;
    }

    public static byte[] blueprint(String hash) {
        Playback current = playback;
        return current == null ? null : current.blueprints.get(hash);
    }

    private static void saveLibrary(Recording target, Path pack, Path devices, Path fx) {
        try {
            Path source = pack == null ? ServerLibraryArchive.captureForReplay(devices, fx).zip() : pack;
            synchronized (target.file) {
                if (API.recordingFile() != target.file) return;
                try (OutputStream out = API.write(target.file, LIBRARY)) { Files.copy(source, out); }
            }
        } catch (IOException | RuntimeException error) {
            LogUtils.getLogger().warn("Cannot archive the AeroIE replay library", error);
        }
    }

    private static void load(Playback current) {
        Path temporary = null;
        try {
            Path folder = ServerLibraryArchive.cache().resolve("client/replay");
            Files.createDirectories(folder);
            temporary = Files.createTempFile(folder, "replay-library-", ".part");
            try (InputStream in = API.open(current.file, LIBRARY)) {
                if (in != null) {
                    try (OutputStream out = Files.newOutputStream(temporary)) {
                        long length = copyBounded(in, out, ServerLibraryArchive.MAX_BYTES);
                        if (length == 0) throw new IOException("Empty AeroIE replay library");
                    }
                    mountLibrary(current, folder, temporary);
                }
            } catch (IOException error) {
                if (playback == current) LogUtils.getLogger().warn("Cannot mount the archived AeroIE library", error);
            }
            // Older recordings already contain ordinary S2C asset packets. Index them once, independent of seek order.
            if (API.protocol(current.file) == 767) {
                try (InputStream in = API.open(current.file, "recording.tmcpr")) {
                    if (in != null) scan(current, folder, temporary, new DataInputStream(new BufferedInputStream(in)));
                }
            }
        } catch (IOException | RuntimeException error) {
            if (playback == current) LogUtils.getLogger().warn("Cannot load AeroIE assets from this replay", error);
        } finally {
            if (temporary != null) try { Files.deleteIfExists(temporary); } catch (IOException ignored) { }
        }
    }

    private static long copyBounded(InputStream in, OutputStream out, int maximum) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long length = 0;
        for (int count; (count = in.read(buffer)) != -1; ) {
            length += count;
            if (length > maximum) throw new IOException("AeroIE replay archive exceeds its size limit");
            out.write(buffer, 0, count);
        }
        return length;
    }

    private static void mountLibrary(Playback current, Path folder, Path temporary) throws IOException {
        String hash = ServerLibraryArchive.hash(temporary);
        Path pack = folder.resolve(hash + ".zip");
        if (!Files.isRegularFile(pack) || !hash.equals(ServerLibraryArchive.hash(pack))) {
            Files.copy(temporary, pack, StandardCopyOption.REPLACE_EXISTING);
        }
        Path root = ServerLibraryArchive.install(pack, hash, folder);
        current.pack = pack;
        current.root = root;
    }

    private static void scan(Playback current, Path folder, Path temporary, DataInputStream input) throws IOException {
        Map<UUID, WorldObjTransfer> structures = new HashMap<>();
        ByteArrayOutputStream blueprint = null;
        String blueprintHash = null;
        int blueprintLength = 0;
        byte[] frame = new byte[WorldObjAsset.CHUNK_BYTES + 256];
        String libraryHash = null;
        int libraryOffset = 0, libraryLength = 0;
        while (playback == current) {
            try { input.readInt(); } catch (EOFException end) { break; } // Timestamp is immaterial for immutable assets.
            int size = input.readInt();
            if (size < 0 || size > 16 * 1024 * 1024) throw new IOException("Invalid replay packet size");
            if (size > frame.length) { input.skipNBytes(size); continue; }
            input.readFully(frame, 0, size);
            if (size < 2 || frame[0] != PLAY_CUSTOM_PAYLOAD_1_21_1) continue;
            var buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(frame, 0, size));
            try {
                buffer.readVarInt();
                var channel = buffer.readResourceLocation();
                if (channel.equals(WorldObjPackets.Asset.TYPE.id())) {
                    var packet = WorldObjPackets.Asset.CODEC.decode(buffer);
                    if (current.structures.containsKey(packet.id())) continue;
                    WorldObjTransfer transfer = structures.get(packet.id());
                    if (packet.offset() == 0 && structures.size() < 32)
                        structures.put(packet.id(), transfer = new WorldObjTransfer(packet.total()));
                    if (transfer == null) continue;
                    transfer.append(packet.offset(), packet.total(), packet.chunk());
                    if (transfer.complete()) {
                        structures.remove(packet.id());
                        current.retain(current.structures, packet.id(), transfer.bytes());
                    }
                } else if (channel.equals(BlueprintAssetPackets.Chunk.TYPE.id())) {
                    var packet = BlueprintAssetPackets.Chunk.CODEC.decode(buffer);
                    // Blueprint downloads are sequential and can exceed the world OBJ size limit.
                    if (current.blueprints.containsKey(packet.hash())) continue;
                    if (packet.offset() == 0 && packet.hash().matches("[a-f0-9]{64}")
                            && packet.total() > 0 && packet.total() <= BlueprintAssetBundle.MAX_BYTES) {
                        blueprintHash = packet.hash();
                        blueprintLength = packet.total();
                        blueprint = new ByteArrayOutputStream(blueprintLength);
                    }
                    if (blueprint == null || !packet.hash().equals(blueprintHash) || packet.total() != blueprintLength
                            || packet.offset() != blueprint.size() || packet.bytes().length == 0
                            || packet.bytes().length > blueprintLength - blueprint.size()) continue;
                    blueprint.writeBytes(packet.bytes());
                    if (blueprint.size() == blueprintLength) {
                        byte[] bytes = blueprint.toByteArray();
                        if (blueprintHash.equals(BlueprintAssetBundle.hash(bytes)))
                            current.retain(current.blueprints, blueprintHash, bytes);
                        blueprint = null;
                    }
                } else if (current.pack == null && channel.equals(ServerLibraryPackets.Chunk.TYPE.id())) {
                    var packet = ServerLibraryPackets.Chunk.CODEC.decode(buffer);
                    if (packet.offset() == 0 && packet.hash().matches("[a-f0-9]{64}")
                            && packet.total() > 0 && packet.total() <= ServerLibraryArchive.MAX_BYTES) {
                        libraryHash = packet.hash();
                        libraryLength = packet.total();
                        libraryOffset = 0;
                        Files.write(temporary, new byte[0]);
                    }
                    if (!packet.hash().equals(libraryHash) || packet.total() != libraryLength
                            || packet.offset() != libraryOffset || packet.bytes().length == 0
                            || packet.bytes().length > libraryLength - libraryOffset) continue;
                    Files.write(temporary, packet.bytes(), StandardOpenOption.APPEND);
                    libraryOffset += packet.bytes().length;
                    if (libraryOffset == libraryLength && libraryHash.equals(ServerLibraryArchive.hash(temporary))) {
                        mountLibrary(current, folder, temporary);
                    }
                }
            } catch (RuntimeException ignored) {
                // Replay files can contain malformed or unrelated payloads. Skip individual frames.
            } finally { buffer.release(); }
        }
    }

    private record ReplayApi(Field replayInstance, Method getHandler, Method getPlaybackFile,
                             Field recordingInstance, Method getConnectionHandler, Method getPacketListener,
                             Field recordedFileField, Method get, Method write, Method orNull,
                             Method metadata, Method protocolVersion) {
        static ReplayApi find() {
            if (!ModList.get().isLoaded("reforgedplaymod") && !ModList.get().isLoaded("replaymod")) return null;
            try {
                Class<?> replay = Class.forName("com.replaymod.replay.ReplayModReplay");
                Method getHandler = replay.getMethod("getReplayHandler");
                Method getPlaybackFile = getHandler.getReturnType().getMethod("getReplayFile");
                Class<?> file = getPlaybackFile.getReturnType();
                Class<?> recording = Class.forName("com.replaymod.recording.ReplayModRecording");
                Method getConnection = recording.getMethod("getConnectionEventHandler");
                Method getListener = getConnection.getReturnType().getMethod("getPacketListener");
                Field recordingFile = getListener.getReturnType().getDeclaredField("replayFile");
                recordingFile.setAccessible(true);
                Method get = file.getMethod("get", String.class);
                Method metadata = file.getMethod("getMetaData");
                return new ReplayApi(replay.getField("instance"), getHandler, getPlaybackFile,
                        recording.getField("instance"), getConnection, getListener, recordingFile, get,
                        file.getMethod("write", String.class), get.getReturnType().getMethod("orNull"),
                        metadata, metadata.getReturnType().getMethod("getRawProtocolVersionOr0"));
            } catch (ReflectiveOperationException | LinkageError error) {
                LogUtils.getLogger().warn("AeroIE could not initialize ReforgedPlay compatibility", error);
                return null;
            }
        }

        Object playbackFile() {
            try {
                Object instance = replayInstance.get(null);
                Object handler = instance == null ? null : getHandler.invoke(instance);
                return handler == null ? null : getPlaybackFile.invoke(handler);
            } catch (ReflectiveOperationException error) { return null; }
        }

        Object recordingFile() {
            try {
                Object instance = recordingInstance.get(null);
                Object handler = instance == null ? null : getConnectionHandler.invoke(instance);
                Object listener = handler == null ? null : getPacketListener.invoke(handler);
                return listener == null ? null : recordedFileField.get(listener);
            } catch (ReflectiveOperationException error) { return null; }
        }

        InputStream open(Object file, String name) throws IOException {
            try { return (InputStream) orNull.invoke(get.invoke(file, name)); }
            catch (ReflectiveOperationException error) { throw new IOException(error); }
        }

        OutputStream write(Object file, String name) throws IOException {
            try { return (OutputStream) write.invoke(file, name); }
            catch (ReflectiveOperationException error) { throw new IOException(error); }
        }

        int protocol(Object file) throws IOException {
            try { return (int) protocolVersion.invoke(metadata.invoke(file)); }
            catch (ReflectiveOperationException error) { throw new IOException(error); }
        }
    }
}
