package com.kodu16.vsie.integration.blueprint;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceDefinition;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.*;

/** Bounded, content-addressed portable files; paths are data, never archive extraction commands. */
public record BlueprintAssetBundle(String definition, Map<String, byte[]> files) {
    public static final int MAX_BYTES = 16 * 1024 * 1024;
    public static final int MAX_RAW_BYTES = 32 * 1024 * 1024;
    public static final int MAX_FILE_BYTES = 8 * 1024 * 1024;
    public BlueprintAssetBundle { files = Collections.unmodifiableMap(new TreeMap<>(files)); }

    public static String safePath(String value) {
        if (value.isBlank() || value.startsWith("/") || value.contains("\\") || value.contains(":")
                || value.contains("\u0000") || Arrays.stream(value.split("/", -1)).anyMatch(p -> p.isEmpty() || p.equals(".") || p.equals("..")))
            throw new IllegalArgumentException("Unsafe blueprint asset path");
        if (!(value.startsWith("device/") || value.startsWith("fx/") || value.startsWith("sound/")))
            throw new IllegalArgumentException("Unknown blueprint asset root");
        String lower = value.toLowerCase(Locale.ROOT);
        if (!(lower.endsWith(".obj") || lower.endsWith(".mtl") || lower.endsWith(".png")
                || lower.endsWith(".json") || lower.endsWith(".fx") || (value.startsWith("sound/") && lower.endsWith(".ogg"))))
            throw new IllegalArgumentException("Unsupported blueprint asset file");
        return value;
    }

    public byte[] encode() throws IOException {
        // Share the definition transport budget with item and crafting snapshots.
        byte[] json = definition.getBytes(StandardCharsets.UTF_8);
        if (files.size() > 256 || json.length > CustomDeviceDefinition.MAX_JSON_LENGTH) throw new IOException("Blueprint package limit");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeInt(1);
            out.writeInt(json.length); out.write(json); out.writeInt(files.size());
            long raw = json.length;
            for (var entry : files.entrySet()) {
                safePath(entry.getKey()); byte[] file = entry.getValue(); raw += file.length;
                if (file.length > MAX_FILE_BYTES || raw > MAX_RAW_BYTES) throw new IOException("Blueprint package limit");
                out.writeUTF(entry.getKey()); out.writeInt(file.length); out.write(file);
            }
        }
        if (bytes.size() > MAX_BYTES) throw new IOException("Blueprint package limit");
        return bytes.toByteArray();
    }

    public static BlueprintAssetBundle decode(byte[] bundle) throws IOException {
        if (bundle.length == 0 || bundle.length > MAX_BYTES) throw new IOException("Blueprint package limit");
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bundle)))) {
            if (in.readInt() != 1) throw new IOException("Unknown blueprint asset version");
            int length = in.readInt();
            if (length < 0 || length > CustomDeviceDefinition.MAX_JSON_LENGTH) throw new IOException("Definition limit");
            byte[] json = in.readNBytes(length);
            if (json.length != length) throw new EOFException();
            int count = in.readInt();
            if (count < 0 || count > 256) throw new IOException("Blueprint file limit");
            Map<String, byte[]> files = new TreeMap<>(); long raw = length;
            for (int i = 0; i < count; i++) {
                String path = safePath(in.readUTF()); int size = in.readInt(); raw += size;
                if (size < 0 || size > MAX_FILE_BYTES || raw > MAX_RAW_BYTES) throw new IOException("Blueprint file limit");
                byte[] file = in.readNBytes(size);
                if (file.length != size || files.put(path, file) != null) throw new IOException("Invalid blueprint file");
            }
            if (in.read() != -1) throw new IOException("Trailing blueprint data");
            return new BlueprintAssetBundle(new String(json, StandardCharsets.UTF_8), files);
        } catch (IllegalArgumentException e) { throw new IOException(e); }
    }

    public static String hash(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
