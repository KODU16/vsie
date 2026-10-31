package com.kodu16.vsie.content.worldobj;

import org.joml.Matrix3f;
import org.joml.Matrix3d;
import org.joml.Vector3f;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/** Create's signed axis permutations, evaluated locally to avoid large Sable-coordinate float loss. */
public final class WorldObjSymmetry {
    private WorldObjSymmetry() { }
    public record Operation(int x, int z, int u, int w) {
        public Vector3f vector(Vector3f v) { return new Vector3f(x * v.x + z * v.z, v.y, u * v.x + w * v.z); }
        public Vector3f cellOffset() { return new Vector3f((1 - x - z) / 2F, 0, (1 - u - w) / 2F); }
        public Matrix3f matrix() { return new Matrix3f(x, 0, u, 0, 1, 0, z, 0, w); }
        public boolean reversesWinding() { return x * w - z * u < 0; }
        public Operation after(Operation b) { return new Operation(x*b.x+z*b.u, x*b.z+z*b.w, u*b.x+w*b.u, u*b.z+w*b.w); }
    }
    public static final Operation X = new Operation(-1, 0, 0, 1), Z = new Operation(1, 0, 0, -1),
            D1 = new Operation(0, -1, -1, 0), D2 = new Operation(0, 1, 1, 0);

    public static List<Operation> operations(String type, int orientation) {
        return switch (type) {
            case "plane" -> List.of(orientation == 0 ? Z : X);
            case "cross_plane" -> orientation == 0 ? List.of(X, Z, X.after(Z)) : List.of(D1, D2, D1.after(D2));
            case "triple_plane" -> List.of(X, Z, X.after(Z), D1, D1.after(X), D1.after(Z), D1.after(X.after(Z)));
            default -> List.of();
        };
    }

    /** Conjugating rotation keeps positive editable scales; the reflected mesh carries handedness. */
    public static WorldObjTransform transform(WorldObjTransform t, Operation op) {
        // Keep the decomposition orthogonal in double precision, especially near gimbal lock.
        var a = new Matrix3d(op.matrix());
        var rotation = new Matrix3d().rotateZ(Math.toRadians(t.rz()))
                .rotateY(Math.toRadians(t.ry())).rotateX(Math.toRadians(t.rx()));
        var r = new Matrix3d(a).mul(rotation).mul(new Matrix3d(a).transpose());
        // atan2 avoids asin precision loss near +/-90 degrees; at gimbal lock retain the combined Z/X angle.
        double cosY = Math.hypot(r.m00(), r.m01());
        var euler = cosY < 1.0E-6
                ? new Vector3f(0, (float)Math.atan2(-r.m02(), cosY), (float)Math.atan2(-r.m10(), r.m11()))
                : new Vector3f((float)Math.atan2(r.m12(), r.m22()), (float)Math.atan2(-r.m02(), cosY), (float)Math.atan2(r.m01(), r.m00()));
        var p = op.vector(new Vector3f(t.px(), t.py(), t.pz()));
        var v = op.vector(new Vector3f(t.tx(), t.ty(), t.tz())).add(op.cellOffset());
        return WorldObjTransform.from(new float[]{p.x, p.y, p.z,
                Math.abs(op.x)*t.sx()+Math.abs(op.z)*t.sz(), t.sy(), Math.abs(op.u)*t.sx()+Math.abs(op.w)*t.sz(),
                v.x, v.y, v.z, (float)Math.toDegrees(euler.x), (float)Math.toDegrees(euler.y), (float)Math.toDegrees(euler.z)});
    }

    /** Reflect OBJ positions/normals and reverse face winding, leaving textures/emission untouched. */
    public static WorldObjAsset asset(WorldObjAsset source, Operation op) throws IOException {
        StringBuilder result = new StringBuilder();
        for (String line : source.obj().split("\\R")) {
            String[] tokens = line.strip().split("\\s+");
            if (tokens[0].equals("v") || tokens[0].equals("vn")) {
                var v = op.vector(new Vector3f(Float.parseFloat(tokens[1]), Float.parseFloat(tokens[2]), Float.parseFloat(tokens[3])));
                result.append(String.format(Locale.ROOT, "%s %.9g %.9g %.9g\n", tokens[0], v.x, v.y, v.z));
            } else if (tokens[0].equals("f") && op.reversesWinding()) {
                result.append('f'); for (int i = tokens.length - 1; i > 0; i--) result.append(' ').append(tokens[i]);
                result.append('\n');
            } else result.append(line).append('\n');
        }
        return new WorldObjAsset(result.toString(), source.png().clone());
    }

    public static float[] region(int ox, int oy, int oz, int width, int height, int depth, Operation op) {
        var extent = op.vector(new Vector3f(width, height, depth));
        var min = op.vector(new Vector3f(ox, oy, oz)).add(op.cellOffset())
                .add(Math.min(0, extent.x), 0, Math.min(0, extent.z));
        return new float[]{min.x, min.y, min.z, Math.abs(extent.x), height, Math.abs(extent.z)};
    }
}
