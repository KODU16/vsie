package com.kodu16.vsie.content.aeroie_custom.export.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceStorage;
import com.kodu16.vsie.content.aeroie_custom.CustomDeviceAssetPackage;
import com.kodu16.vsie.content.aeroie_custom.export.RegionExportSelection;
import com.kodu16.vsie.content.aeroie_custom.export.RegionObjExportContract;
import com.mojang.blaze3d.platform.NativeImage;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.io.IOException;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Converts world-space baked block quads into one OBJ, one MTL, and one padded texture atlas. */
public final class RegionObjExporter {
    public static final long MAX_BLOCKS = 1_000_000L;
    private static final int MAX_QUADS = 2_000_000;
    private static final int PADDING = 4;
    private static final int MAX_ATLAS_SIZE = 8192;

    private RegionObjExporter() {
    }

    /** Captures a save-local structure entirely in memory, with no Components/library writes. */
    public static LocalExport captureLocal(ClientLevel level, RegionExportSelection selection) throws IOException {
        if (!selection.isIn(level) || selection.volume() > com.kodu16.vsie.content.worldobj.WorldObjAsset.MAX_BLOCKS)
            throw new IOException("Invalid or oversized local selection");
        CapturedRegion captured = capture(level, selection, true);
        if (captured.skippedDynamicBlocks != 0 || captured.skippedUnloadedBlocks != 0 || captured.quads.isEmpty()
                || captured.quads.size() > 40000) throw new IOException("Structure cannot be completely captured");
        Atlas atlas = packAtlas(captured.sprites, 2048);
        try {
            if (atlas.size > 2048) throw new IOException("Structure texture atlas exceeds 2048 pixels");
            java.io.StringWriter source = new java.io.StringWriter();
            try (BufferedWriter writer = new BufferedWriter(source)) {
                writeObj(writer, "local_structure", captured, atlas, false);
            }
            long fingerprint = com.kodu16.vsie.content.worldobj.WorldObjAsset.HASH_SEED;
            BlockPos min = selection.min(), max = selection.max();
            for (int y = min.getY(); y <= max.getY(); y++)
                for (int z = min.getZ(); z <= max.getZ(); z++)
                    for (int x = min.getX(); x <= max.getX(); x++)
                        fingerprint = com.kodu16.vsie.content.worldobj.WorldObjAsset.appendState(fingerprint,
                                net.minecraft.world.level.block.Block.getId(level.getBlockState(new BlockPos(x, y, z))));
            byte[] bundle = new com.kodu16.vsie.content.worldobj.WorldObjAsset(source.toString(), atlas.image.asByteArray()).encode();
            return new LocalExport(bundle, fingerprint);
        } finally {
            atlas.image.close();
        }
    }

    public record LocalExport(byte[] bundle, long fingerprint) { }

    /** A read-only five-block context mesh shares the anchor's world/ship coordinate space. */
    public static PreviewExport captureContext(ClientLevel level, BlockPos anchor, int width, int height, int depth) throws IOException {
        return captureContext(level, anchor, width, height, depth, com.kodu16.vsie.content.worldobj.WorldObjSpace.id(level, anchor));
    }

    /** The source origin can differ from the anchor; keep the anchor's ship as the authority. */
    public static PreviewExport captureContext(ClientLevel level, BlockPos anchor, int width, int height, int depth, java.util.UUID space) throws IOException {
        RegionExportSelection selection = new RegionExportSelection(level.dimension().location(), anchor.offset(-5, -5, -5),
                anchor.offset(width + 4, height + 4, depth + 4));
        // Use the anchor's space even when the expanded minimum falls outside a ship's allocated plot.
        CapturedRegion captured = capture(level, selection, true, space);
        if (captured.quads.isEmpty()) return null;
        Atlas atlas = packAtlas(captured.sprites, 2048);
        try {
            java.io.StringWriter source = new java.io.StringWriter();
            try (BufferedWriter writer = new BufferedWriter(source)) { writeObj(writer, "context", captured, atlas, false); }
            return new PreviewExport(new com.kodu16.vsie.content.worldobj.WorldObjAsset(source.toString(), atlas.image.asByteArray()), selection.min());
        } finally { atlas.image.close(); }
    }

    public record PreviewExport(com.kodu16.vsie.content.worldobj.WorldObjAsset asset, BlockPos min) { }

    public static ExportTask beginExport(ClientLevel level, RegionExportSelection selection, String folder, String name) throws IOException {
        if (!selection.isIn(level) || selection.volume() > MAX_BLOCKS) throw new IOException("Invalid or oversized export selection");
        if (Sable.HELPER.getContaining(level, selection.first()) != null || Sable.HELPER.getContaining(level, selection.second()) != null)
            throw new IOException("Sable sublevel selections are not supported");
        return new ExportTask(level, selection, CustomDeviceStorage.normalizeRelativePath(folder), normalizeName(name));
    }

    public static ExportResult export(ClientLevel level, RegionExportSelection selection,
                                      String folderPath, String requestedName) throws IOException {
        if (!selection.isIn(level)) {
            throw new IOException("The saved selection belongs to another dimension");
        }
        if (selection.volume() > MAX_BLOCKS) {
            throw new IOException("Selection exceeds " + MAX_BLOCKS + " blocks");
        }
        SubLevel firstSubLevel = Sable.HELPER.getContaining(level, selection.first());
        SubLevel secondSubLevel = Sable.HELPER.getContaining(level, selection.second());
        if (firstSubLevel != null || secondSubLevel != null) {
            throw new IOException("Sable sublevel selections are not supported");
        }
        String name = normalizeName(requestedName);
        String normalizedFolder = CustomDeviceStorage.normalizeRelativePath(folderPath);
        CapturedRegion captured = capture(level, selection);
        if (captured.quads.isEmpty()) {
            throw new IOException("No baked block faces were found in the selection");
        }
        Atlas atlas = packAtlas(captured.sprites);
        try {
            CustomDeviceAssetPackage assetPackage = CustomDeviceAssetPackage.named(name);
            Path componentsRoot = CustomDeviceStorage.componentsRoot();
            Path folderRoot = componentsRoot.resolve(normalizedFolder).normalize();
            if (!folderRoot.startsWith(componentsRoot)) {
                throw new IOException("Export folder escapes the AeroIE Components root");
            }
            Path packageDirectory = folderRoot.resolve(assetPackage.name()).normalize();
            Files.createDirectories(packageDirectory);
            Path obj = folderRoot.resolve(assetPackage.modelPath()).normalize();
            Path mtl = folderRoot.resolve(assetPackage.materialPath()).normalize();
            Path texture = folderRoot.resolve(assetPackage.texturePath()).normalize();
            writeFilesAtomically(name, captured, atlas, obj, mtl, texture);
            return new ExportResult(obj, mtl, texture, captured.nonAirBlocks, captured.quads.size(),
                    captured.skippedDynamicBlocks, captured.skippedUnloadedBlocks);
        } finally { atlas.image.close(); }
    }

    /** Client-thread model/pixel snapshots followed by background-only atlas encoding and file writes. */
    public static final class ExportTask {
        private final ClientLevel level;
        private final long volume, started = System.nanoTime();
        private final String folder, name;
        private final RegionExportSelection selection;
        private CaptureSession capture;
        private TextureAtlasSprite atlasMarker;
        private long nextProgressLog;
        private final Map<ResourceLocation, PixelSnapshot> pixels = new LinkedHashMap<>();
        private List<TextureAtlasSprite> pixelSources;
        private int spriteIndex, pixelIndex;
        private PixelSnapshot currentPixels;
        private java.util.concurrent.CompletableFuture<ExportResult> saving;
        private volatile String stage = "prepare";
        private volatile long completed, total;
        private boolean cancelled;
        private ExportTask(ClientLevel level, RegionExportSelection selection, String folder, String name) {
            this.level = level; this.folder = folder; this.name = name; volume = selection.volume(); total = volume;
            // Defer atlas/model access until the task is visible and can report its own stage.
            this.selection = selection;
            logStage();
        }
        private static TextureAtlasSprite atlasMarker() {
            return Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS)
                    .getSprite(net.minecraft.client.renderer.texture.MissingTextureAtlasSprite.getLocation());
        }
        private void phase(String stage, long total) { this.completed = 0; this.total = total; this.stage = stage; logStage(); }
        private void logStage() { com.mojang.logging.LogUtils.getLogger().info("[AeroIE OBJ] {} stage={} work={}", name, stage, total); }
        public Progress progress() {
            long amount = completed;
            // Pixel copying runs on the UI thread; publish its partial row without volatile writes per pixel.
            if (stage.equals("pixels") && currentPixels != null) amount += pixelIndex;
            return new Progress(stage, amount, total, (System.nanoTime()-started)/1_000_000_000L);
        }
        public boolean isSaving() { return saving != null && !saving.isDone(); }
        public boolean done() { return saving != null && saving.isDone(); }
        public ExportResult result() { return saving.join(); }
        public void cancel() { if (saving == null) { cancelled = true; pixels.clear(); pixelSources = null; } }
        public void advance() throws IOException {
            if (cancelled || saving != null) return;
            if (stage.equals("prepare")) {
                if (Minecraft.getInstance().level != level) throw new IOException("World changed before export");
                capture = new CaptureSession(level, selection, false, null);
                atlasMarker = atlasMarker();
                phase("capture", volume);
                return;
            }
            // A throttled heartbeat distinguishes a progressing large selection from a stuck model.
            if (System.nanoTime() >= nextProgressLog) {
                nextProgressLog = System.nanoTime() + 5_000_000_000L;
                com.mojang.logging.LogUtils.getLogger().info("[AeroIE OBJ] {} stage={} processed={}/{} position={}",
                        name, stage, completed, total, capture.cursor);
            }
            if (Minecraft.getInstance().level != level || atlasMarker() != atlasMarker)
                throw new IOException("World or resource pack changed during export; retry with the new resources");
            long deadline = System.nanoTime() + 4_000_000L;
            if (stage.equals("capture")) {
                boolean ready = capture.step(deadline); completed = capture.processed;
                if (!ready) return;
                if (capture.quads.isEmpty()) throw new IOException("No baked block faces were found in the selection");
                Map<ResourceLocation, TextureAtlasSprite> unique = new LinkedHashMap<>();
                for (var sprite : capture.sprites.values()) unique.putIfAbsent(sprite.contents().name(), sprite);
                pixelSources = List.copyOf(unique.values());
                long count = 0;
                for (var sprite : pixelSources) {
                    int w = sprite.contents().width(), h = sprite.contents().height();
                    if (w+2*PADDING > MAX_ATLAS_SIZE || h+2*PADDING > MAX_ATLAS_SIZE) throw new IOException("Source sprite exceeds export atlas size");
                    count += (long)w*h;
                }
                if (count > (long)MAX_ATLAS_SIZE*MAX_ATLAS_SIZE) throw new IOException("Source textures exceed export pixel budget");
                phase("pixels", count); return;
            }
            while (spriteIndex < pixelSources.size()) {
                var sprite = pixelSources.get(spriteIndex);
                if (currentPixels == null) {
                    int w = sprite.contents().width(), h = sprite.contents().height();
                    currentPixels = new PixelSnapshot(w, h, new int[Math.multiplyExact(w, h)]); pixelIndex = 0;
                }
                while (pixelIndex < currentPixels.rgba.length) {
                    int index = pixelIndex++;
                    currentPixels.rgba[index] = sprite.getPixelRGBA(0, index % currentPixels.width, index / currentPixels.width);
                    if ((pixelIndex & 255) == 0 && System.nanoTime() >= deadline) return;
                }
                completed += currentPixels.rgba.length;
                pixels.put(sprite.contents().name(), currentPixels); currentPixels = null; spriteIndex++;
                if (System.nanoTime() >= deadline) return;
            }
            completed = total;
            pixelSources = null;
            phase("atlas", 0);
            // All mutable sprite pixels have been copied; no worker reads world/models or live image storage.
            saving = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    ExportResult result = saveSnapshot(capture.result(), pixels, folder, name, this);
                    phase("complete", 0); return result;
                } catch (Exception ex) {
                    com.mojang.logging.LogUtils.getLogger().error("[AeroIE OBJ] {} failed in {}", name, stage, ex);
                    throw new java.util.concurrent.CompletionException(ex);
                } finally { pixels.clear(); }
            });
        }
    }
    public record Progress(String stage, long completed, long total, long elapsedSeconds) { }
    private record PixelSnapshot(int width, int height, int[] rgba) { }

    private static ExportResult saveSnapshot(CapturedRegion captured, Map<ResourceLocation, PixelSnapshot> pixels,
            String folder, String name, ExportTask task) throws IOException {
        Atlas atlas = packAtlas(captured.sprites, MAX_ATLAS_SIZE, pixels, task);
        try {
            var asset = CustomDeviceAssetPackage.named(name);
            Path root = CustomDeviceStorage.componentsRoot();
            Path folderRoot = root.resolve(folder).normalize();
            if (!folderRoot.startsWith(root)) throw new IOException("Export folder escapes Components root");
            Files.createDirectories(folderRoot.resolve(asset.name()));
            Path obj = folderRoot.resolve(asset.modelPath()), mtl = folderRoot.resolve(asset.materialPath()), png = folderRoot.resolve(asset.texturePath());
            writeFilesAtomically(name, captured, atlas, obj, mtl, png, task);
            return new ExportResult(obj, mtl, png, captured.nonAirBlocks, captured.quads.size(), captured.skippedDynamicBlocks, captured.skippedUnloadedBlocks);
        } finally { atlas.image.close(); }
    }

    private static CapturedRegion capture(ClientLevel level, RegionExportSelection selection) throws IOException {
        return capture(level, selection, false);
    }

    private static CapturedRegion capture(ClientLevel level, RegionExportSelection selection, boolean sameSpace) throws IOException {
        return capture(level, selection, sameSpace, com.kodu16.vsie.content.worldobj.WorldObjSpace.id(level, selection.first()));
    }

    private static CapturedRegion capture(ClientLevel level, RegionExportSelection selection, boolean sameSpace, java.util.UUID space) throws IOException {
        CaptureSession session = new CaptureSession(level, selection, sameSpace, space);
        while (!session.step(Long.MAX_VALUE)) { }
        return session.result();
    }

    /** Model and world APIs stay on the client thread, but large selections yield between short slices. */
    private static final class CaptureSession {
        private final ClientLevel level;
        private final boolean sameSpace;
        private final java.util.UUID space;
        private final BlockPos min, max;
        private final BlockRenderDispatcher dispatcher;
        private final BlockColors colors;
        private final List<TextureAtlasSprite> blockSprites;
        private final Map<Long, TextureAtlasSprite> resolvedSprites = new java.util.HashMap<>();
        private final List<CapturedQuad> quads = new ArrayList<>();
        private final Map<AtlasKey, TextureAtlasSprite> sprites = new LinkedHashMap<>();
        private final RandomSource random = RandomSource.create();
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        private int x, y, z, nonAir, skippedDynamic, skippedUnloaded;
        private long processed;
        private boolean done;
        CaptureSession(ClientLevel level, RegionExportSelection selection, boolean sameSpace, java.util.UUID space) {
            this.level = level; this.sameSpace = sameSpace; this.space = space;
            min = selection.min(); max = selection.max(); x = min.getX(); y = min.getY(); z = min.getZ();
            var mc = Minecraft.getInstance(); dispatcher = mc.getBlockRenderer(); colors = mc.getBlockColors();
            blockSprites = List.copyOf(mc.getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS).getTextures().values());
        }
        boolean step(long deadline) throws IOException {
            while (!done) {
                readBlock(); processed++;
                if (++x > max.getX()) { x = min.getX(); if (++z > max.getZ()) { z = min.getZ(); if (++y > max.getY()) done = true; } }
                if (System.nanoTime() >= deadline) break;
            }
            return done;
        }
        private void readBlock() throws IOException {
            cursor.set(x, y, z);
            if (!com.kodu16.vsie.content.worldobj.WorldObjSpace.loaded(level, cursor)
                    || (sameSpace && !java.util.Objects.equals(space, com.kodu16.vsie.content.worldobj.WorldObjSpace.id(level, cursor)))) {
                skippedUnloaded++;
                return;
            }
            BlockState state = level.getBlockState(cursor);
            if (state.isAir()) {
                return;
            }
            nonAir++;
            if (state.getRenderShape() != RenderShape.MODEL) {
                skippedDynamic++;
                return;
            }
            BakedModel model = dispatcher.getBlockModel(state);
            ModelData modelData = model.getModelData(level, cursor, state, level.getModelData(cursor));
            Vec3 offset = state.getOffset(level, cursor);
            long seed = state.getSeed(cursor);
            // Modded small models may only expose geometry for their actual chunk render layer.
            random.setSeed(seed);
            List<net.minecraft.client.renderer.RenderType> layers = new ArrayList<>(model.getRenderTypes(state, random, modelData).asList());
            if (layers.isEmpty()) layers.add(null);
            for (var renderLayer : layers) {
                for (Direction direction : Direction.values()) {
                    BlockPos neighbor = cursor.relative(direction);
                    if (shouldCullRegionFace(level, state, cursor, neighbor, direction, min, max, sameSpace, space)) {
                        continue;
                    }
                    random.setSeed(seed);
                    appendQuads(quads, sprites, model.getQuads(state, direction, random, modelData, renderLayer),
                            colors, level, state, cursor, min, offset, isEmissive(state, level, cursor),
                            blockSprites, resolvedSprites);
                    ensureQuadLimit(quads);
                }
                random.setSeed(seed);
                appendQuads(quads, sprites, model.getQuads(state, null, random, modelData, renderLayer),
                        colors, level, state, cursor, min, offset, isEmissive(state, level, cursor),
                        blockSprites, resolvedSprites);
                ensureQuadLimit(quads);
            }
        }
        CapturedRegion result() { return new CapturedRegion(quads, sprites, nonAir, skippedDynamic, skippedUnloaded); }
    }

    private static boolean isEmissive(BlockState state, ClientLevel level, BlockPos pos) {
        return state.getLightEmission(level, pos) > 0;
    }

    private static boolean isInside(BlockPos pos, BlockPos min, BlockPos max) {
        return pos.getX() >= min.getX() && pos.getX() <= max.getX()
                && pos.getY() >= min.getY() && pos.getY() <= max.getY()
                && pos.getZ() >= min.getZ() && pos.getZ() <= max.getZ();
    }

    private static boolean shouldCullRegionFace(ClientLevel level, BlockState state, BlockPos pos,
                                                BlockPos neighbor, Direction direction, BlockPos min, BlockPos max, boolean sameSpace, java.util.UUID space) {
        if (!isInside(neighbor, min, max)) {
            return false;
        }
        // A skipped/unloaded neighbor cannot occlude a face in the captured preview.
        if (!com.kodu16.vsie.content.worldobj.WorldObjSpace.loaded(level, neighbor)
                || (sameSpace && !java.util.Objects.equals(space, com.kodu16.vsie.content.worldobj.WorldObjSpace.id(level, neighbor))))
            return false;
        BlockState neighborState = level.getBlockState(neighbor);
        if (neighborState.isAir() || neighborState.getRenderShape() != RenderShape.MODEL) {
            return false;
        }
        // Vanilla face shapes handle slabs/stairs and identical glass, retaining uncovered partial faces.
        return !net.minecraft.world.level.block.Block.shouldRenderFace(state, level, pos, direction, neighbor);
    }

    private static void ensureQuadLimit(List<CapturedQuad> quads) throws IOException {
        if (quads.size() > MAX_QUADS) {
            throw new IOException("Export exceeds " + MAX_QUADS + " visible model faces; reduce the selection");
        }
    }

    private static void appendQuads(List<CapturedQuad> output, Map<AtlasKey, TextureAtlasSprite> sprites,
                                    List<BakedQuad> input, BlockColors colors, ClientLevel level, BlockState state,
                                    BlockPos pos, BlockPos origin, Vec3 offset, boolean emissive,
                                    List<TextureAtlasSprite> blockSprites, Map<Long, TextureAtlasSprite> resolvedSprites) {
        for (BakedQuad quad : input) {
            int tint = quad.isTinted() ? colors.getColor(state, level, pos, quad.getTintIndex()) : 0xFFFFFF;
            if (tint == -1) {
                tint = 0xFFFFFF;
            }
            float[] xyz = new float[12];
            float[] uv = new float[8];
            float[] rawUv = new float[8];
            int[] data = quad.getVertices();
            for (int vertex = 0; vertex < 4; vertex++) {
                int base = vertex * IQuadTransformer.STRIDE;
                // Keep source-model fractions before any float conversion of large ship plot coordinates.
                xyz[vertex * 3] = com.kodu16.vsie.content.worldobj.WorldObjRenderCoordinates.localVertex(
                        Float.intBitsToFloat(data[base + IQuadTransformer.POSITION]), pos.getX(), origin.getX(), (float) offset.x);
                xyz[vertex * 3 + 1] = com.kodu16.vsie.content.worldobj.WorldObjRenderCoordinates.localVertex(
                        Float.intBitsToFloat(data[base + IQuadTransformer.POSITION + 1]), pos.getY(), origin.getY(), (float) offset.y);
                xyz[vertex * 3 + 2] = com.kodu16.vsie.content.worldobj.WorldObjRenderCoordinates.localVertex(
                        Float.intBitsToFloat(data[base + IQuadTransformer.POSITION + 2]), pos.getZ(), origin.getZ(), (float) offset.z);
                rawUv[vertex * 2] = Float.intBitsToFloat(data[base + IQuadTransformer.UV0]);
                rawUv[vertex * 2 + 1] = Float.intBitsToFloat(data[base + IQuadTransformer.UV0 + 1]);
            }
            TextureAtlasSprite sourceSprite = resolveSprite(quad.getSprite(), blockSprites, rawUv, resolvedSprites);
            AtlasKey key = new AtlasKey(sourceSprite.contents().name(), tint & 0xFFFFFF);
            sprites.putIfAbsent(key, sourceSprite);
            for (int vertex = 0; vertex < 4; vertex++) {
                float localU = sourceSprite.getUOffset(rawUv[vertex * 2]);
                float localV = sourceSprite.getVOffset(rawUv[vertex * 2 + 1]);
                float[] expanded = expandShrunkUv(localU, localV, sourceSprite, rawUv);
                if (expanded[0] != localU || expanded[1] != localV) {
                    localU = expanded[0];
                    localV = expanded[1];
                }
                float clampedU = Mth.clamp(localU, 0.0F, 1.0F);
                float clampedV = Mth.clamp(localV, 0.0F, 1.0F);
                uv[vertex * 2] = clampedU;
                uv[vertex * 2 + 1] = clampedV;
            }
            output.add(new CapturedQuad(xyz, uv, quad.getDirection(), key, emissive));
        }
    }

    private static TextureAtlasSprite resolveSprite(TextureAtlasSprite fallback, List<TextureAtlasSprite> blockSprites,
                                                    float[] rawUv, Map<Long, TextureAtlasSprite> resolvedSprites) {
        float centerU = 0.0F;
        float centerV = 0.0F;
        for (int vertex = 0; vertex < 4; vertex++) {
            centerU += rawUv[vertex * 2];
            centerV += rawUv[vertex * 2 + 1];
        }
        centerU /= 4.0F;
        centerV /= 4.0F;
        if (containsUv(fallback, centerU, centerV)) {
            return fallback;
        }
        // Repeated modded quads with mismatched sprite metadata must not rescan the entire atlas per face.
        long key = ((long)Float.floatToIntBits(centerU) << 32) | (Float.floatToIntBits(centerV) & 0xFFFFFFFFL);
        if (resolvedSprites.containsKey(key)) {
            TextureAtlasSprite cached = resolvedSprites.get(key);
            return cached == null ? fallback : cached;
        }
        for (TextureAtlasSprite candidate : blockSprites) {
            if (containsUv(candidate, centerU, centerV)) {
                resolvedSprites.put(key, candidate); return candidate;
            }
        }
        resolvedSprites.put(key, null);
        return fallback;
    }

    private static boolean containsUv(TextureAtlasSprite sprite, float u, float v) {
        return u >= sprite.getU0() && u <= sprite.getU1()
                && v >= sprite.getV0() && v <= sprite.getV1();
    }

    private static float[] expandShrunkUv(float localU, float localV, TextureAtlasSprite sprite, float[] rawUv) {
        float shrink = sprite.uvShrinkRatio();
        if (shrink <= 0.0F || shrink >= 1.0F) {
            return new float[]{localU, localV};
        }
        float centerU = 0.0F;
        float centerV = 0.0F;
        for (int vertex = 0; vertex < 4; vertex++) {
            centerU += sprite.getUOffset(rawUv[vertex * 2]);
            centerV += sprite.getVOffset(rawUv[vertex * 2 + 1]);
        }
        centerU /= 4.0F;
        centerV /= 4.0F;
        // Function: FaceBakery slightly shrinks atlas UVs; standalone OBJ atlases need the unshrunk face span.
        return new float[]{
                centerU + (localU - centerU) / (1.0F - shrink),
                centerV + (localV - centerV) / (1.0F - shrink)
        };
    }

    private static boolean isDegenerateQuad(float[] xyz) {
        float ax = xyz[3] - xyz[0];
        float ay = xyz[4] - xyz[1];
        float az = xyz[5] - xyz[2];
        float bx = xyz[6] - xyz[0];
        float by = xyz[7] - xyz[1];
        float bz = xyz[8] - xyz[2];
        float cx = ay * bz - az * by;
        float cy = az * bx - ax * bz;
        float cz = ax * by - ay * bx;
        return cx * cx + cy * cy + cz * cz <= 1.0E-8F;
    }

    private static Atlas packAtlas(Map<AtlasKey, TextureAtlasSprite> sprites) throws IOException {
        return packAtlas(sprites, MAX_ATLAS_SIZE);
    }

    private static Atlas packAtlas(Map<AtlasKey, TextureAtlasSprite> sprites, int maxSize) throws IOException {
        return packAtlas(sprites, maxSize, null, null);
    }

    private static Atlas packAtlas(Map<AtlasKey, TextureAtlasSprite> sprites, int maxSize,
            Map<ResourceLocation, PixelSnapshot> snapshots, ExportTask task) throws IOException {
        List<AtlasEntry> entries = sprites.entrySet().stream()
                .map(entry -> new AtlasEntry(entry.getKey(), entry.getValue(), 0, 0))
                .sorted(Comparator.comparingInt((AtlasEntry entry) -> entry.sprite.contents().height()).reversed())
                .toList();
        int atlasSize = 256;
        List<AtlasEntry> placed = null;
        while (atlasSize <= maxSize && placed == null) {
            placed = tryPlace(entries, atlasSize);
            if (placed == null) {
                atlasSize *= 2;
            }
        }
        if (placed == null) {
            throw new IOException("Texture atlas exceeds " + maxSize + "x" + maxSize);
        }

        Map<AtlasKey, AtlasEntry> byKey = new LinkedHashMap<>();
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, atlasSize, atlasSize, true);
        if (task != null) task.phase("atlas", placed.stream().mapToLong(e -> (long)(e.sprite.contents().width()+2*PADDING)*(e.sprite.contents().height()+2*PADDING)).sum());
        try {
            for (AtlasEntry entry : placed) {
                byKey.put(entry.key, entry);
                copyWithPadding(image, entry, snapshots, task);
            }
        } catch (RuntimeException | Error ex) { image.close(); throw ex; }
        return new Atlas(image, atlasSize, byKey);
    }

    private static List<AtlasEntry> tryPlace(List<AtlasEntry> entries, int size) {
        List<AtlasEntry> placed = new ArrayList<>(entries.size());
        int x = 0;
        int y = 0;
        int rowHeight = 0;
        for (AtlasEntry entry : entries) {
            int slotWidth = entry.sprite.contents().width() + PADDING * 2;
            int slotHeight = entry.sprite.contents().height() + PADDING * 2;
            if (slotWidth > size || slotHeight > size) {
                return null;
            }
            if (x + slotWidth > size) {
                x = 0;
                y += rowHeight;
                rowHeight = 0;
            }
            if (y + slotHeight > size) {
                return null;
            }
            placed.add(new AtlasEntry(entry.key, entry.sprite, x + PADDING, y + PADDING));
            x += slotWidth;
            rowHeight = Math.max(rowHeight, slotHeight);
        }
        return placed;
    }

    private static void copyWithPadding(NativeImage target, AtlasEntry entry, Map<ResourceLocation, PixelSnapshot> snapshots, ExportTask task) {
        PixelSnapshot snapshot = snapshots == null ? null : snapshots.get(entry.key.sprite);
        // Background atlas assembly must never fall back to live texture pixels.
        if (snapshots != null && snapshot == null) {
            throw new IllegalStateException("Missing texture snapshot: " + entry.key.sprite);
        }
        int width = entry.sprite.contents().width();
        int height = entry.sprite.contents().height();
        for (int dy = -PADDING; dy < height + PADDING; dy++) {
            for (int dx = -PADDING; dx < width + PADDING; dx++) {
                int sourceX = Mth.clamp(dx, 0, width - 1);
                int sourceY = Mth.clamp(dy, 0, height - 1);
                int sourcePixel = snapshot == null ? entry.sprite.getPixelRGBA(0, sourceX, sourceY) : snapshot.rgba[sourceY * snapshot.width + sourceX];
                int pixel = tintAbgr(sourcePixel, entry.key.tint);
                target.setPixelRGBA(entry.x + dx, entry.y + dy, pixel);
            }
            if (task != null) task.completed += width + 2*PADDING;
        }
    }

    private static int tintAbgr(int abgr, int tint) {
        int alpha = abgr >>> 24;
        int red = (abgr & 0xFF) * ((tint >>> 16) & 0xFF) / 255;
        int green = ((abgr >>> 8) & 0xFF) * ((tint >>> 8) & 0xFF) / 255;
        int blue = ((abgr >>> 16) & 0xFF) * (tint & 0xFF) / 255;
        return alpha << 24 | blue << 16 | green << 8 | red;
    }

    private static void writeFilesAtomically(String name, CapturedRegion captured, Atlas atlas,
                                             Path obj, Path mtl, Path texture) throws IOException {
        writeFilesAtomically(name, captured, atlas, obj, mtl, texture, null);
    }

    private static void writeFilesAtomically(String name, CapturedRegion captured, Atlas atlas,
                                             Path obj, Path mtl, Path texture, ExportTask task) throws IOException {
        Path root = obj.getParent();
        // Clean up earlier temporary files even if a later allocation fails.
        Path objTemp = null;
        Path mtlTemp = null;
        Path textureTemp = null;
        try {
            objTemp = Files.createTempFile(root, name + "_", ".obj.tmp");
            mtlTemp = Files.createTempFile(root, name + "_", ".mtl.tmp");
            textureTemp = Files.createTempFile(root, name + "_", ".png");
            if (task != null) task.phase("write_obj", captured.quads.size());
            writeObj(objTemp, name, captured, atlas, task);
            if (task != null) task.phase("write_mtl", 0);
            Files.writeString(mtlTemp, buildMtl(name), StandardCharsets.UTF_8);
            if (task != null) task.phase("write_png", 0);
            atlas.image.writeToFile(textureTemp);
            if (task != null) task.phase("publish", 0);
            replace(objTemp, obj);
            replace(mtlTemp, mtl);
            replace(textureTemp, texture);
        } finally {
            if (objTemp != null) Files.deleteIfExists(objTemp);
            if (mtlTemp != null) Files.deleteIfExists(mtlTemp);
            if (textureTemp != null) Files.deleteIfExists(textureTemp);
        }
    }

    private static void writeObj(Path path, String name, CapturedRegion captured, Atlas atlas, ExportTask task) throws IOException {
        // Function: stream large OBJ files so a valid but detailed selection cannot allocate a second full mesh-sized string.
        try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            writeObj(writer, name, captured, atlas, true, task);
        }
    }

    /** The same geometry writer serves file exports and embedded save assets. */
    private static void writeObj(BufferedWriter writer, String name, CapturedRegion captured, Atlas atlas,
                                 boolean externalMaterialLibrary) throws IOException {
        writeObj(writer, name, captured, atlas, externalMaterialLibrary, null);
    }

    private static void writeObj(BufferedWriter writer, String name, CapturedRegion captured, Atlas atlas,
                                 boolean externalMaterialLibrary, ExportTask task) throws IOException {
            writer.write("# AeroIE world-region export\n");
            writer.write("# Origin is the minimum selected block corner; one block equals one unit.\n");
            if (externalMaterialLibrary) writer.write("mtllib " + name + ".mtl\n");
            writer.write("o " + name + "\n");
            int normalIndex = 1;
            String currentMaterial = "";
            for (int quadIndex = 0; quadIndex < captured.quads.size(); quadIndex++) {
                CapturedQuad quad = captured.quads.get(quadIndex);
                String material = quad.emissive ? "atlas_emissive" : "atlas";
                if (!material.equals(currentMaterial)) {
                    writer.write("usemtl " + material + '\n');
                    currentMaterial = material;
                }
                int index = RegionObjExportContract.vertexIndexForQuad(quadIndex);
                AtlasEntry entry = atlas.entries.get(quad.atlasKey);
                for (int vertex = 0; vertex < 4; vertex++) {
                    // Round-trip float strings avoid a heavyweight Formatter allocation for every exported vertex.
                    writer.write("v " + Float.toString(quad.xyz[vertex * 3]) + " " + Float.toString(quad.xyz[vertex * 3 + 1])
                            + " " + Float.toString(quad.xyz[vertex * 3 + 2]) + "\n");
                }
                for (int vertex = 0; vertex < 4; vertex++) {
                    float u = (entry.x + quad.uv[vertex * 2] * entry.sprite.contents().width()) / atlas.size;
                    float topV = (entry.y + quad.uv[vertex * 2 + 1] * entry.sprite.contents().height()) / atlas.size;
                    writer.write("vt " + Float.toString(u) + " " + Float.toString(1.0F - topV) + "\n");
                }
                writer.write("vn " + quad.direction.getStepX() + " " + quad.direction.getStepY() + " " + quad.direction.getStepZ() + "\n");
                writer.write("f " + index + '/' + index + '/' + normalIndex + ' '
                        + (index + 1) + '/' + (index + 1) + '/' + normalIndex + ' '
                        + (index + 2) + '/' + (index + 2) + '/' + normalIndex + ' '
                        + (index + 3) + '/' + (index + 3) + '/' + normalIndex + '\n');
                normalIndex++;
                if (task != null && ((quadIndex & 511) == 0 || quadIndex + 1 == captured.quads.size())) task.completed = quadIndex + 1;
            }
    }

    private static String buildMtl(String name) {
        return "# AeroIE texture atlas\nnewmtl atlas\nKa 1.000 1.000 1.000\nKd 1.000 1.000 1.000\n"
                + "Ks 0.000 0.000 0.000\nd 1.0\nillum 1\nmap_Kd " + name + ".png\n\n"
                + "newmtl atlas_emissive\n# aeroie_emissive true\nKa 1.000 1.000 1.000\n"
                + "Kd 1.000 1.000 1.000\nKe 1.000 1.000 1.000\n"
                + "Ks 0.000 0.000 0.000\nd 1.0\nillum 1\nmap_Kd " + name + ".png\n";
    }

    private static void replace(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException atomicMoveUnsupported) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String normalizeName(String input) {
        String normalized = input == null ? "" : input.trim().toLowerCase(Locale.ROOT);
        if (!normalized.matches("[a-z0-9][a-z0-9_-]{0,63}")) {
            throw new IllegalArgumentException("Export name must use 1-64 lowercase letters, digits, _ or -");
        }
        return normalized;
    }

    public record ExportResult(Path obj, Path mtl, Path texture, int blocks, int quads,
                               int skippedDynamicBlocks, int skippedUnloadedBlocks) {
    }

    private record AtlasKey(ResourceLocation sprite, int tint) {
    }

    private record CapturedQuad(float[] xyz, float[] uv, Direction direction, AtlasKey atlasKey, boolean emissive) {
    }

    private record CapturedRegion(List<CapturedQuad> quads, Map<AtlasKey, TextureAtlasSprite> sprites,
                                  int nonAirBlocks, int skippedDynamicBlocks, int skippedUnloadedBlocks) {
    }

    private record AtlasEntry(AtlasKey key, TextureAtlasSprite sprite, int x, int y) {
    }

    private record Atlas(NativeImage image, int size, Map<AtlasKey, AtlasEntry> entries) {
    }

}
