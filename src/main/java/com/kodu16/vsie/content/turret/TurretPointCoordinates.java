package com.kodu16.vsie.content.turret;

import org.joml.Vector3d;

/** Shared promotion of rendered block-local muzzle coordinates into normal/Sable block space. */
public final class TurretPointCoordinates {
    private TurretPointCoordinates() { }

    public static Vector3d fromLocal(int x, int y, int z, float lx, float ly, float lz) {
        // Promote before addition: int + float otherwise rounds fractional muzzle offsets at Sable plot coordinates.
        return new Vector3d((double) x + lx, (double) y + ly, (double) z + lz);
    }
}
