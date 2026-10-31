package com.kodu16.vsie.content.worldobj;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** In-memory OBJ/PNG bundle; no path, material library, or external asset folder is needed. */
public record WorldObjAsset(String obj, byte[] png) {
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    public static final int MAX_OBJ_BYTES = 8 * 1024 * 1024;
    public static final int MAX_BLOCKS = 4096;
    public static final int CHUNK_BYTES = 24000;
    public static final long HASH_SEED = 0xcbf29ce484222325L;

    public static long appendState(long hash, int stateId) {
        return (hash ^ stateId) * 0x100000001b3L;
    }

    public byte[] encode() throws IOException {
        byte[] mesh = obj.getBytes(StandardCharsets.UTF_8);
        if (mesh.length > MAX_OBJ_BYTES || png.length > MAX_BYTES) throw new IOException("Structure is too detailed");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeInt(1);
            out.writeInt(mesh.length);
            out.write(mesh);
            out.writeInt(png.length);
            out.write(png);
        }
        if (bytes.size() > MAX_BYTES) throw new IOException("Structure exceeds the 2 MiB save budget");
        return bytes.toByteArray();
    }

    /** Bounded decoded vertices provide the render box for an imported independent bone. */
    public float[] bounds() throws IOException {
        float[] b = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        try (BufferedReader reader = new BufferedReader(new StringReader(obj))) {
            String line;
            while ((line = reader.readLine()) != null) if (line.startsWith("v ")) {
                String[] p = line.split("\\s+");
                for (int i = 0; i < 3; i++) { float v = Float.parseFloat(p[i + 1]); b[i] = Math.min(b[i], v); b[i + 3] = Math.max(b[i + 3], v); }
            }
        }
        return b;
    }

    public static WorldObjAsset decode(byte[] bundle) throws IOException {
        if (bundle.length == 0 || bundle.length > MAX_BYTES) throw new IOException("Invalid asset size");
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bundle)))) {
            if (in.readInt() != 1) throw new IOException("Unsupported asset format");
            byte[] mesh = readBytes(in, MAX_OBJ_BYTES);
            byte[] texture = readBytes(in, MAX_BYTES);
            if (in.read() != -1) throw new IOException("Trailing asset data");
            validatePng(texture);
            String obj = new String(mesh, StandardCharsets.UTF_8);
            validateMesh(obj);
            return new WorldObjAsset(obj, texture);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid OBJ asset", e);
        }
    }

    private static byte[] readBytes(DataInputStream in, int limit) throws IOException {
        int length = in.readInt();
        if (length < 1 || length > limit) throw new IOException("Invalid expanded asset size");
        byte[] data = in.readNBytes(length);
        if (data.length != length) throw new EOFException("Truncated asset");
        return data;
    }

    private static void validatePng(byte[] png) throws IOException {
        byte[] signature = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
        if (png.length < 33) throw new IOException("Invalid PNG");
        for (int i = 0; i < 8; i++) if (png[i] != signature[i]) throw new IOException("Invalid PNG signature");
        ByteBuffer header = ByteBuffer.wrap(png);
        int width = header.getInt(16), height = header.getInt(20);
        if (header.getInt(8) != 13 || header.getInt(12) != 0x49484452
                || width < 1 || height < 1 || width > 2048 || height > 2048) throw new IOException("Invalid PNG dimensions");
        // Verify the actual image before replacing source blocks, not merely a crafted PNG header.
        java.awt.image.BufferedImage decoded = javax.imageio.ImageIO.read(new ByteArrayInputStream(png));
        if (decoded == null || decoded.getWidth() != width || decoded.getHeight() != height) throw new IOException("Invalid PNG contents");
        decoded.flush();
    }

    private static void validateMesh(String obj) throws IOException {
        int vertices = 0, uvs = 0, normals = 0, faces = 0, lines = 0;
        try (BufferedReader reader = new BufferedReader(new StringReader(obj))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (++lines > 500000 || line.length() > 1024) throw new IOException("OBJ is too detailed");
                String[] p = line.strip().split("\\s+");
                switch (p[0]) {
                    case "v", "vt", "vn" -> {
                        int size = p[0].equals("vt") ? 3 : 4;
                        if (p.length != size) throw new IOException("Invalid vertex");
                        for (int i = 1; i < size; i++) {
                            float value = Float.parseFloat(p[i]);
                            if (!Float.isFinite(value) || Math.abs(value) > 128) throw new IOException("Invalid vertex coordinate");
                        }
                        switch (p[0]) { case "v" -> vertices++; case "vt" -> uvs++; default -> normals++; }
                    }
                    case "f" -> {
                        if (p.length != 5 || ++faces > 40000) throw new IOException("Expected bounded quad mesh");
                        for (int i = 1; i <= 4; i++) {
                            String[] indexes = p[i].split("/");
                            if (indexes.length != 3) throw new IOException("Missing face indexes");
                            int[] limits = {vertices, uvs, normals};
                            for (int j = 0; j < 3; j++) {
                                int index = Integer.parseInt(indexes[j]);
                                if (index < 1 || index > limits[j]) throw new IOException("Invalid face index");
                            }
                        }
                    }
                    case "", "o" -> { }
                    case "usemtl" -> {
                        if (p.length != 2 || !(p[1].equals("atlas") || p[1].equals("atlas_emissive")))
                            throw new IOException("Invalid material");
                    }
                    default -> {
                        if (!p[0].startsWith("#")) throw new IOException("External OBJ directives are not permitted");
                    }
                }
            }
        } catch (NumberFormatException e) {
            throw new IOException("Invalid OBJ number", e);
        }
        if (faces == 0) throw new IOException("Empty OBJ");
    }
}
