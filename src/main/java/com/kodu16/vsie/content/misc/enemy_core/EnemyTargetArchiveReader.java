package com.kodu16.vsie.content.misc.enemy_core;

import dev.ryanhcode.sable.sublevel.storage.holding.GlobalSavedSubLevelPointer;
import dev.ryanhcode.sable.sublevel.storage.holding.SavedSubLevelPointer;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelSerializer;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.nbt.*;
import net.minecraft.world.level.ChunkPos;

/** Read Sable 2.0.3 holding pointers without opening its write-capable storage or loading world chunks. */
final class EnemyTargetArchiveReader {
    private static final Pattern REGION = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.slvlr");
    private EnemyTargetArchiveReader() { }

    record Result(List<EnemyTargetIndex.Entry> entries, boolean complete) { }

    static Result scan(Path folder) throws IOException {
        var result = new ArrayList<EnemyTargetIndex.Entry>();
        boolean complete = true;
        if (!Files.isDirectory(folder)) return new Result(result, false);
        try (var paths = Files.newDirectoryStream(folder, "*.slvlr")) {
            for (Path region : paths) {
                var match = REGION.matcher(region.getFileName().toString());
                if (!match.matches()) continue;
                int rx = Integer.parseInt(match.group(1)), rz = Integer.parseInt(match.group(2));
                String stem = "r." + rx + "." + rz;
                try (var file = FileChannel.open(region, StandardOpenOption.READ)) {
                    ByteBuffer header = read(file, 0, 4096);
                    for (int index = 0; index < 1024; index++) {
                        int span = header.getInt(index * 4);
                        if (span == 0) continue;
                        CompoundTag holding = record(file, span, 128, folder.resolve(stem + ".r"), index);
                        if (holding == null) continue;
                        ChunkPos chunk = new ChunkPos(rx * 32 + index % 32, rz * 32 + index / 32);
                        for (int packed : holding.getIntArray("pointers")) {
                            var pointer = SavedSubLevelPointer.unpack(packed);
                            String storage = stem + "." + pointer.storageIndex();
                            Path dataPath = folder.resolve(storage + ".slvls");
                            if (!Files.isRegularFile(dataPath)) { complete = false; continue; }
                            try (var dataFile = FileChannel.open(dataPath, StandardOpenOption.READ)) {
                                int slot = Short.toUnsignedInt(pointer.subLevelIndex());
                                if (slot >= 1024) continue;
                                int dataSpan = read(dataFile, slot * 4L, 4).getInt();
                                CompoundTag tag = record(dataFile, dataSpan, 4096, folder.resolve(storage + ".s"), slot);
                                if (tag == null) continue;
                                var data = SubLevelSerializer.fromData(tag);
                                var entry = EnemyTargetIndex.fromStored(data, new GlobalSavedSubLevelPointer(
                                        chunk, pointer.storageIndex(), pointer.subLevelIndex()));
                                if (entry != null) result.add(entry);
                            }
                        }
                    }
                } catch (IOException | RuntimeException exception) {
                    complete = false;
                    // One damaged or concurrently rewritten region must not hide all other saved targets.
                    // Archive inventory error handling is usable without initializing Minecraft's logging helpers.
                    System.getLogger(EnemyTargetArchiveReader.class.getName()).log(
                            System.Logger.Level.WARNING, "Unable to index Sable target region " + region, exception);
                }
            }
        }
        return new Result(result, complete);
    }

    private static CompoundTag record(FileChannel file, int span, int sectorSize, Path external, int index) throws IOException {
        int start = span >>> 8, sectors = span & 255;
        if (start == 0 || sectors == 0) return null;
        long offset = (long) start * sectorSize;
        ByteBuffer prefix = read(file, offset, 5);
        int length = prefix.getInt(), flags = Byte.toUnsignedInt(prefix.get());
        if (length < 1) throw new IOException("Invalid Sable record size");
        InputStream payload;
        if ((flags & 16) != 0) {
            payload = Files.newInputStream(external.resolve(index + ".slvl"));
        } else {
            if (length > (long) sectors * sectorSize - 4) throw new IOException("Truncated Sable record");
            payload = new ByteArrayInputStream(read(file, offset + 5, length - 1).array());
        }
        // Detect the native gzip stream; also accept Sable's uncompressed storage option.
        try (var input = new BufferedInputStream(payload)) {
            input.mark(2);
            int first = input.read(), second = input.read();
            input.reset();
            var budget = NbtAccounter.create(64L * 1024 * 1024);
            return first == 0x1f && second == 0x8b ? NbtIo.readCompressed(input, budget)
                    : NbtIo.read(new DataInputStream(input), budget);
        }
    }

    private static ByteBuffer read(FileChannel file, long offset, int length) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(length);
        while (buffer.hasRemaining()) {
            int count = file.read(buffer, offset + buffer.position());
            if (count < 0) throw new EOFException("Truncated Sable archive");
            if (count == 0) throw new IOException("Sable archive read made no progress");
        }
        return buffer.flip();
    }
}
