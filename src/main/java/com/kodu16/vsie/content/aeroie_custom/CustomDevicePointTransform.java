package com.kodu16.vsie.content.aeroie_custom;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import com.kodu16.vsie.content.turret.TurretMountAxes;

/** Keeps point synchronization independent of the camera and containing ship render pose. */
public final class CustomDevicePointTransform {
    private CustomDevicePointTransform() { }

    public static Matrix4f toBlockLocal(Matrix4f blockOrigin, Matrix4f renderedPoint) {
        // Retain mounting and bone transforms, but undo the camera/ship render pose.
        return new Matrix4f(blockOrigin).invert().mul(renderedPoint);
    }

    /** Mirrors the authored origin on the server, including root transforms and mounting. */
    public static Vector3f modelOrigin(CustomDeviceDefinition definition, String facing) {
        Matrix4f pose = mountPose(definition, facing);
        CustomDeviceDefinition.Bone root = definition.findBone("root");
        if (root != null) {
            pose.translate(root.position[0], root.position[1], root.position[2])
                    .translate(root.pivot[0], root.pivot[1], root.pivot[2])
                    .rotateZ((float) Math.toRadians(root.rotation[2]))
                    .rotateY((float) Math.toRadians(root.rotation[1]))
                    .rotateX((float) Math.toRadians(root.rotation[0]))
                    .scale(root.scale[0], root.scale[1], root.scale[2])
                    .translate(-root.pivot[0], -root.pivot[1], -root.pivot[2]);
        }
        return pose.transformPosition(new Vector3f());
    }

    /** Shared pre-bone transform for server muzzle evaluation and the rendered model origin. */
    public static Matrix4f mountPose(CustomDeviceDefinition definition, String facing) {
        // Rotate around the block center, then remove the authored placement pivot.
        Matrix4f pose = new Matrix4f().translation(0.5F, 0.5F, 0.5F);
        if ("turret".equals(definition.deviceType)) {
            TurretMountAxes.Mount mount = TurretMountAxes.mount(facing);
            pose.rotateX((float) Math.toRadians(mount.rotateXDegrees()))
                    .rotateZ((float) Math.toRadians(mount.rotateZDegrees()));
        } else if ("thruster".equals(definition.deviceType) || "decoration".equals(definition.deviceType)) {
            // Authored OBJ +Z and native Gecko -Z share the ordinary part's placed facing/exhaust axis.
            var direction=net.minecraft.core.Direction.byName(facing);
            if(direction==null)direction=net.minecraft.core.Direction.NORTH;
            if("thruster".equals(definition.deviceType))direction=direction.getOpposite();
            pose.rotate(new org.joml.Quaternionf().rotationTo(0,0,definition.isGeckoAsset()?-1:1,
                    direction.getStepX(),direction.getStepY(),direction.getStepZ()));
        } else {
            switch (facing) {
                case "south" -> pose.rotateY((float) Math.PI);
                case "west" -> pose.rotateY((float) Math.PI / 2);
                case "east" -> pose.rotateY((float) Math.PI * 1.5F);
                case "up" -> pose.rotateX((float) Math.PI / 2);
                case "down" -> pose.rotateX(-(float) Math.PI / 2);
                default -> { }
            }
            // Ordinary weapons face -Z; assembled meshes author their muzzle along +Z.
            if("weapon".equals(definition.deviceType) && !definition.isGeckoAsset())pose.rotateY((float)Math.PI);
        }
        float[] anchor = CustomDeviceAnchor.rootPivotOffset(definition);
        pose.translate(anchor[0] - 0.5F, anchor[1] - 0.5F, anchor[2] - 0.5F);
        return pose;
    }
}
