package com.kodu16.vsie.content.worldobj;

import java.io.ByteArrayOutputStream;

/** Strict ordered reassembly keeps payloads below Minecraft's serverbound packet limit. */
public final class WorldObjTransfer {
    private final int total;
    private final ByteArrayOutputStream bytes;

    public WorldObjTransfer(int total) {
        if (total < 1 || total > WorldObjAsset.MAX_BYTES) throw new IllegalArgumentException("Invalid transfer size");
        this.total = total;
        this.bytes = new ByteArrayOutputStream(total);
    }

    public void append(int offset, int total, byte[] chunk) {
        if (total != this.total || offset != bytes.size() || chunk.length < 1
                || chunk.length > WorldObjAsset.CHUNK_BYTES || chunk.length > this.total - bytes.size())
            throw new IllegalArgumentException("Invalid asset chunk");
        bytes.writeBytes(chunk);
    }

    public boolean complete() { return bytes.size() == total; }
    public byte[] bytes() {
        if (!complete()) throw new IllegalStateException("Transfer is incomplete");
        return bytes.toByteArray();
    }
}
