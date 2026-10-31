package com.kodu16.vsie.foundation.projectile;

import java.io.*;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** One collision bit per 4x4x4 region; partial solid blocks deliberately occupy their region. */
public record CollisionSnapshot(int minY, int height, long[] cells, long[] fluidCells) {
    private static final int LEGACY_MAGIC = 0x41494332;
    private static final int MAGIC = 0x41494333;

    // Legacy callers and old files contain only solid collision bits; fluid hints are independent.
    public CollisionSnapshot(int minY,int height,long[] cells) { this(minY,height,cells,new long[cells.length]); }
    public static final int CELL_SIZE = 4;

    public static int wordCount(int height) { return (height + 15) / 16; }
    public int index(int x, int y, int z) {
        return ((y - minY) >> 2) * 16 + ((z & 15) >> 2) * 4 + ((x & 15) >> 2);
    }

    public boolean solidAt(int x, int y, int z) {
        if (y < minY || y >= minY + height) return false;
        int index = index(x,y,z);
        return (cells[index >>> 6] & (1L << (index & 63))) != 0;
    }

    public boolean cbcCandidateAt(int x,int y,int z) {
        if (y < minY || y >= minY+height) return false;
        int index=index(x,y,z);
        return ((cells[index>>>6] | fluidCells[index>>>6]) & (1L << (index&63))) != 0;
    }

    public byte[] encode() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
            out.writeInt(MAGIC);
            out.writeInt(minY);
            out.writeInt(height);
            for (long cell : cells) out.writeLong(cell);
            for (long cell : fluidCells) out.writeLong(cell);
        }
        return bytes.toByteArray();
    }

    public static CollisionSnapshot decode(byte[] bytes) throws IOException {
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(bytes)))) {
            int magic=in.readInt();
            if (magic != MAGIC && magic != LEGACY_MAGIC) throw new IOException("Unknown collision cache version");
            int minY = in.readInt(), height = in.readInt();
            // Bound allocations before trusting save-local data, including decompression output.
            if (height <= 0 || height > 4096 || minY < -1_000_000 || minY > 1_000_000) throw new IOException("Invalid collision height");
            long[] cells = new long[wordCount(height)];
            for (int i = 0; i < cells.length; i++) cells[i] = in.readLong();
            long[] fluids=new long[cells.length];
            if (magic == MAGIC) for (int i=0;i<fluids.length;i++) fluids[i]=in.readLong();
            if (in.read() != -1) throw new IOException("Trailing collision data");
            return new CollisionSnapshot(minY, height, cells,fluids);
        }
    }
}
