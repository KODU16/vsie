package com.kodu16.vsie.content.aeroie_custom;

import org.joml.Matrix4f;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3f;

/** Resolves authored firepoint pivots through the fixed custom-turret skeleton. */
public final class CustomTurretFirepointTransform {
    private CustomTurretFirepointTransform() {
    }

    public static float[] localFirepoint(CustomDeviceDefinition definition, int index,
                                         float pitchRadians, float yawRadians) {
        CustomDeviceDefinition.Bone firepoint = definition.findBone("firepoint" + index);
        if (firepoint == null) {
            return new float[]{0.0F, 0.0F, 0.0F};
        }
        Matrix4f transform = parentTransform(definition, firepoint, pitchRadians, yawRadians);
        Vector3f point = transform.transformPosition(
                firepoint.position[0] + firepoint.pivot[0],
                firepoint.position[1] + firepoint.pivot[1],
                firepoint.position[2] + firepoint.pivot[2], new Vector3f());
        return new float[]{point.x, point.y, point.z};
    }

    /** Authoritative attachment position in the placed block, never a delayed client render sample. */
    public static Vector3f blockFirepoint(CustomDeviceDefinition definition, int index, String facing,
                                          float pitch, float yaw) {
        if (definition.usesOriginFirepoint()) return CustomDevicePointTransform.modelOrigin(definition, facing);
        float[] point = localFirepoint(definition, index, pitch, yaw);
        return CustomDevicePointTransform.mountPose(definition, facing).transformPosition(new Vector3f(point));
    }

    /** Solve against the muzzle at the requested pose, rather than waiting several ticks for its offset to settle. */
    public static double[] aimAngles(CustomDeviceDefinition definition, Vector3dc targetInBlock, String facing,
                                      float currentPitch, float currentYaw) {
        return aimAngles(definition,1,targetInBlock,facing,currentPitch,currentYaw);
    }

    /** Each barrel in a delayed volley has its own offset and must be aligned before it fires. */
    public static double[] aimAngles(CustomDeviceDefinition definition, int firepointIndex, Vector3dc targetInBlock, String facing,
                                      float currentPitch, float currentYaw) {
        Matrix4d inverseMount = new Matrix4d(CustomDevicePointTransform.mountPose(definition, facing)).invert();
        double pitch = currentPitch, yaw = currentYaw;
        for (int iteration = 0; iteration < 8; iteration++) {
            Vector3f muzzle = blockFirepoint(definition,firepointIndex,facing,(float)pitch,(float)yaw);
            Vector3d direction = inverseMount.transformDirection(new Vector3d(targetInBlock).sub(muzzle.x,muzzle.y,muzzle.z));
            if (!direction.isFinite() || direction.lengthSquared() < 1E-12) return null;
            pitch = Math.atan2(direction.y,Math.hypot(direction.x,direction.z));
            yaw = -Math.atan2(direction.x,-direction.z);
        }
        return new double[]{pitch,yaw};
    }

    /** Barrel alignment, shell launch and muzzle FX use the same authored bone axis as rendering. */
    public static Vector3f blockDirection(CustomDeviceDefinition definition, int index, String facing, float pitch, float yaw) {
        var bone = definition.findBone("firepoint" + index);
        Matrix4f transform = CustomDevicePointTransform.mountPose(definition, facing);
        if (bone != null) {
            transform.mul(parentTransform(definition, bone, pitch, yaw))
                    .rotateZ((float)Math.toRadians(bone.rotation[2]))
                    .rotateY((float)Math.toRadians(bone.rotation[1]))
                    .rotateX((float)Math.toRadians(bone.rotation[0]));
        } else {
            var root = definition.findBone("root");
            if (root != null) transform.rotateZ((float)Math.toRadians(root.rotation[2]))
                    .rotateY((float)Math.toRadians(root.rotation[1])).rotateX((float)Math.toRadians(root.rotation[0]));
            // Missing muzzle bones still use the aimed forward axis, rather than a permanently neutral fallback.
            transform.rotateY(definition.isGeckoAsset()?yaw:(float)Math.PI+yaw)
                    .rotateX(definition.isGeckoAsset()?pitch:-pitch);
        }
        return transform.transformDirection(new Vector3f(0,0,definition.isGeckoAsset()?-1:1)).normalize();
    }

    private static Matrix4f parentTransform(CustomDeviceDefinition definition, CustomDeviceDefinition.Bone bone,
                                            float pitchRadians, float yawRadians) {
        Matrix4f transform = new Matrix4f();
        if (bone.parent.isEmpty()) {
            return transform;
        }
        CustomDeviceDefinition.Bone parent = definition.findBone(bone.parent);
        if (parent == null) {
            return transform;
        }
        transform.set(parentTransform(definition, parent, pitchRadians, yawRadians));
        transform.translate(parent.position[0], parent.position[1], parent.position[2]);
        transform.translate(parent.pivot[0], parent.pivot[1], parent.pivot[2]);
        if (definition.isGeckoAsset()) {
            // Gecko adds runtime angles to the authored Euler angles; OBJ composes its +Z-forward adapter.
            transform.rotateZ((float) Math.toRadians(parent.rotation[2]))
                    .rotateY((float) Math.toRadians(parent.rotation[1]) + ("turret".equals(parent.id) ? yawRadians : 0))
                    .rotateX((float) Math.toRadians(parent.rotation[0]) + ("cannon".equals(parent.id) ? pitchRadians : 0));
        } else {
            transform.rotateZ((float) Math.toRadians(parent.rotation[2]));
            transform.rotateY((float) Math.toRadians(parent.rotation[1]));
            transform.rotateX((float) Math.toRadians(parent.rotation[0]));
            transform.rotateY(CustomTurretRuntimePose.yawRadians(parent.id, yawRadians));
            transform.rotateX(CustomTurretRuntimePose.pitchRadians(parent.id, pitchRadians));
        }
        transform.scale(parent.scale[0], parent.scale[1], parent.scale[2]);
        transform.translate(-parent.pivot[0], -parent.pivot[1], -parent.pivot[2]);
        return transform;
    }
}
