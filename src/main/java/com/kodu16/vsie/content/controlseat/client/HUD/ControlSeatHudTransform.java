package com.kodu16.vsie.content.controlseat.client.HUD;

import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Seat-local panel geometry; the camera is only the observer, never the panel's owner or anchor. */
public final class ControlSeatHudTransform {
    private ControlSeatHudTransform() {}

    public static Matrix4d cameraRelative(Matrix4dc shipToWorld, Vector3dc localAnchor,
                                           Vector3dc localForward, Vector3dc cameraWorld) {
        Vector3d forward=new Vector3d(localForward).normalize();
        Vector3d right=new Vector3d(forward).cross(0,1,0);
        if (right.lengthSquared()<1E-12) return null;
        right.normalize();
        Vector3d up=new Vector3d(right).cross(forward).normalize();
        Matrix4d plane=new Matrix4d();
        plane.m00(right.x).m01(right.y).m02(right.z);
        plane.m10(up.x).m11(up.y).m12(up.z);
        plane.m20(-forward.x).m21(-forward.y).m22(-forward.z);
        // Keep plot coordinates, ship translation and camera subtraction in doubles until the final draw matrix.
        Matrix4d result=new Matrix4d(shipToWorld).translate(localAnchor).mul(plane);
        result.m30(result.m30()-cameraWorld.x());
        result.m31(result.m31()-cameraWorld.y());
        result.m32(result.m32()-cameraWorld.z());
        return result;
    }
}
