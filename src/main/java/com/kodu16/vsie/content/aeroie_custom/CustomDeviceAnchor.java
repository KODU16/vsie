package com.kodu16.vsie.content.aeroie_custom;

/** Computes the model translation that places the root pivot at the placed turret block. */
public final class CustomDeviceAnchor {
    private CustomDeviceAnchor() {
    }

    public static float[] rootPivotOffset(CustomDeviceDefinition definition) {
        float[] rootAnchor = rootAnchor(definition);
        // Every placement pivot maps to the geometric block center on all three axes.
        return new float[]{
                0.5F - rootAnchor[0],
                0.5F - rootAnchor[1],
                0.5F - rootAnchor[2]
        };
    }

    public static float[] rootPivotWorldPosition(int blockX, int blockY, int blockZ,
                                                  CustomDeviceDefinition definition) {
        float[] renderOffset = rootPivotOffset(definition);
        float[] rootAnchor = rootAnchor(definition);
        // Function: mirror renderer + root transforms; placement never moves the block by the authored pivot.
        return new float[]{
                blockX + renderOffset[0] + rootAnchor[0],
                blockY + renderOffset[1] + rootAnchor[1],
                blockZ + renderOffset[2] + rootAnchor[2]
        };
    }

    public static int[] placementTarget(int clickedX, int clickedY, int clickedZ,
                                        int faceStepX, int faceStepY, int faceStepZ) {
        // Function: resolve only the clicked face; authored root coordinates must never move the physical block.
        return new int[]{clickedX + faceStepX, clickedY + faceStepY, clickedZ + faceStepZ};
    }

    /** Rest-pose pivot includes every ancestor transform and uses model coordinates, never block coordinates. */
    public static float[] placementPivot(CustomDeviceDefinition definition) {
        CustomDeviceDefinition.Bone selected = definition.findBone(definition.placementOriginBone);
        if (selected == null) return new float[]{0, 0, 0};
        java.util.List<CustomDeviceDefinition.Bone> parents = new java.util.ArrayList<>();
        var parent = definition.findBone(selected.parent);
        while (parent != null && parents.size() < definition.bones.size()) {
            parents.add(parent); parent = definition.findBone(parent.parent);
        }
        org.joml.Matrix4f transform = new org.joml.Matrix4f();
        for (int i = parents.size() - 1; i >= 0; i--) {
            var bone = parents.get(i);
            transform.translate(bone.position[0], bone.position[1], bone.position[2])
                    .translate(bone.pivot[0], bone.pivot[1], bone.pivot[2])
                    .rotateZ((float)Math.toRadians(bone.rotation[2]))
                    .rotateY((float)Math.toRadians(bone.rotation[1]))
                    .rotateX((float)Math.toRadians(bone.rotation[0]))
                    .scale(bone.scale[0], bone.scale[1], bone.scale[2])
                    .translate(-bone.pivot[0], -bone.pivot[1], -bone.pivot[2]);
        }
        var point = transform.transformPosition(new org.joml.Vector3f(selected.position[0]+selected.pivot[0],
                selected.position[1]+selected.pivot[1], selected.position[2]+selected.pivot[2]));
        return new float[]{point.x, point.y, point.z};
    }

    private static float[] rootAnchor(CustomDeviceDefinition definition) {
        if ("decoration".equals(definition.deviceType) && definition.findBone(definition.placementOriginBone) != null) return placementPivot(definition);
        // Native and assembled functional parts both anchor their authored root pivot.
        if ("decoration".equals(definition.deviceType)) {
            // Function: decorations have no semantic root group, even when an ordinary bone happens to use that id.
            return new float[]{0.0F, 0.0F, 0.0F};
        }
        CustomDeviceDefinition.Bone root = definition.findBone("root");
        if (root == null) {
            return new float[]{0.0F, 0.0F, 0.0F};
        }
        return new float[]{
                root.position[0] + root.pivot[0],
                root.position[1] + root.pivot[1],
                root.position[2] + root.pivot[2]
        };
    }
}
