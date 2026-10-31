package com.kodu16.vsie.foundation.projectile;

import java.util.ArrayList;
import java.util.List;

/** Fixed radius-1.5 footprint: nineteen candidates, with no explosion rays or per-hit shape allocation. */
public final class CompactImpactShape {
    public record Offset(int x, int y, int z) {}
    public static final List<Offset> OFFSETS;
    static {
        List<Offset> offsets = new ArrayList<>();
        for (int x = -1; x <= 1; x++)
            for (int y = -1; y <= 1; y++)
                for (int z = -1; z <= 1; z++)
                    if (x * x + y * y + z * z <= 2) offsets.add(new Offset(x, y, z));
        OFFSETS = List.copyOf(offsets);
    }

    private CompactImpactShape() {}
}
