package com.kodu16.vsie.content.controlseat.client;

import com.kodu16.vsie.content.controlseat.client.HUD.ControlSeatHudTransform;
import org.joml.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Exercise real seat/camera transform composition while simulating acceleration, roll and large Sable plot coordinates. */
class SeatHudTransformTest {
    @Test void acceleratingRotatingShipKeepsThePanelStableInItsOwnSeatFrame() {
        Vector3d plot=new Vector3d(30000000,80,-30000000);
        Vector3d mount=new Vector3d(plot).add(.5,-.15,0);
        Vector3d eye=new Vector3d(mount).add(0,1.87,0);
        Vector3d forward=new Vector3d(0,0,1);
        Vector3d anchor=new Vector3d(eye).fma(.9,forward);
        for (double scale : new double[]{.5,1,3}) for (int frame=0;frame<360;frame++) {
            double t=frame/60.0;
            Quaterniond rotation=new Quaterniond().rotateXYZ(.3*t,.7*t,-.5*t);
            Matrix4d ship=new Matrix4d().translation(30000000+100*t+50*t*t,200+t*t,-30000000+70*t*t)
                    .rotate(rotation).scale(scale).translate(new Vector3d(plot).negate());
            Vector3d camera=ship.transformPosition(new Vector3d(eye));
            Matrix4d panel=ControlSeatHudTransform.cameraRelative(ship,anchor,forward,camera);
            Vector3d relative=panel.getTranslation(new Vector3d());
            new Quaterniond(rotation).conjugate().transform(relative);
            assertEquals(0,relative.x,1E-7);
            assertEquals(0,relative.y,1E-7);
            assertEquals(.9*scale,relative.z,1E-7);
            // Conversion after camera subtraction must retain precision at the final Minecraft draw boundary.
            Vector3d drawn=new Vector3d(new Matrix4f(panel).getTranslation(new Vector3f()));
            new Quaterniond(rotation).conjugate().transform(drawn);
            assertEquals(.9*scale,drawn.z,5E-7);
        }
    }

    @Test void movingTheObserverDoesNotMoveOrBillboardTheSeatPanel() {
        Matrix4d ship=new Matrix4d().translation(200,80,-50).rotateXYZ(.3,.7,-.2);
        Vector3d localAnchor=new Vector3d(10,2,5),forward=new Vector3d(1,0,0);
        Vector3d worldAnchor=ship.transformPosition(new Vector3d(localAnchor));
        Matrix4d first=null;
        for (Vector3d camera : new Vector3d[]{new Vector3d(200,82,-51),new Vector3d(204,86,-40),new Vector3d(-100,500,100)}) {
            Matrix4d relative=ControlSeatHudTransform.cameraRelative(ship,localAnchor,forward,camera);
            Vector3d reconstructed=relative.getTranslation(new Vector3d()).add(camera);
            assertEquals(0,reconstructed.distance(worldAnchor),1E-10);
            if (first == null) first=relative;
            else for (int axis=0;axis<3;axis++) {
                assertEquals(0,first.getColumn(axis,new Vector4d()).distance(relative.getColumn(axis,new Vector4d())),1E-12);
            }
        }
    }

    @Test void frameSnapshotCannotBeChangedByALaterRenderPoseSample() {
        Matrix4d mutablePose=new Matrix4d().translation(20,80,10).rotateY(.5);
        Matrix4d frameSnapshot=new Matrix4d(mutablePose);
        Vector3d anchor=new Vector3d(1,2,3),forward=new Vector3d(0,0,-1),camera=new Vector3d(21,81,12);
        Matrix4d before=ControlSeatHudTransform.cameraRelative(frameSnapshot,anchor,forward,camera);
        mutablePose.translate(500,0,200).rotateY(1.2);
        Matrix4d after=ControlSeatHudTransform.cameraRelative(frameSnapshot,anchor,forward,camera);
        assertTrue(before.equals(after,0));
        assertTrue(frameSnapshot.equals(new Matrix4d().translation(20,80,10).rotateY(.5),0));
    }

    @Test void stationaryWorldAndEveryHorizontalSeatFacingUseTheSameAnchorRule() {
        Vector3d anchor=new Vector3d(10.5,81.72,12.9),camera=new Vector3d(10.5,81.72,12);
        for (Vector3d forward : new Vector3d[]{new Vector3d(1,0,0),new Vector3d(-1,0,0),new Vector3d(0,0,1),new Vector3d(0,0,-1)}) {
            Matrix4d panel=ControlSeatHudTransform.cameraRelative(new Matrix4d(),anchor,forward,camera);
            assertEquals(0,panel.getTranslation(new Vector3d()).distance(new Vector3d(anchor).sub(camera)),1E-12);
            assertEquals(0,new Vector3d(panel.m20(),panel.m21(),panel.m22()).distance(new Vector3d(forward).negate()),1E-12);
        }
    }
}
