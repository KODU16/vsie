package com.kodu16.vsie.content.misc.enemy_core;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** A fixed 16-block offset is inside a 64-block hull and can delete projectiles on their first tick. */
class EnemyWeaponGeometryTest {
    @Test void rotatingAndScaledPlotsPreserveThreeTicksOfWorldDisplacementAtLargeStorageCoordinates() {
        var orientation = new org.joml.Quaterniond().rotationXYZ(0.3,1.1,-0.2);
        var scale = new Vector3d(0.1,2,4);
        var worldVelocity = new Vector3d(3,2,7);
        var start = new Vector3d(20481038.5,-807.5,20483081.5);
        var localVelocity = EnemyWeaponGeometry.localMotion(worldVelocity, orientation, scale);
        var end = EnemyWeaponGeometry.advanceSpawn(start, localVelocity);
        var worldDisplacement = orientation.transform(end.sub(start).mul(scale));
        assertEquals(0, worldDisplacement.distance(new Vector3d(worldVelocity).mul(3)), 1E-6);
    }

    @Test void rotatingCannonsInheritTheVelocityOfTheirActualLaunchPoint() {
        var inherited = EnemyWeaponGeometry.structurePointVelocity(new Vector3d(20,0,0),
                new Vector3d(0,2,0), new Vector3d(0,0,5));
        assertEquals(new Vector3d(1.5,0,0), inherited);
        assertEquals(new Vector3d(1,0,0), EnemyWeaponGeometry.structurePointVelocity(
                new Vector3d(20,0,0), new Vector3d(), new Vector3d(0,0,5)));
    }

    @Test void spawnAdvancesThreeTicksAlongFiringDirectionWithAddedSpeed() {
        var initial = EnemyWeaponGeometry.initialVelocity(new Vector3d(0,0,7), new Vector3d(2,0,1));
        assertEquals(new Vector3d(0,0,7 + Math.sqrt(5)), initial);
        assertEquals(new Vector3d(10,20,30 + 3 * (7 + Math.sqrt(5))),
                EnemyWeaponGeometry.advanceSpawn(new Vector3d(10,20,30), initial));
    }

    @Test void spreadSetsDirectionWhileStructureSpeedOnlyChangesAdvanceLength() {
        var initial = EnemyWeaponGeometry.initialVelocity(new Vector3d(0.5,0.25,4), new Vector3d(1,-0.5,0));
        var fired = new Vector3d(0.5,0.25,4);
        assertEquals(fired.length() + Math.sqrt(1.25), initial.length(), 1E-12);
        assertEquals(1, initial.normalize(new Vector3d()).dot(fired.normalize()), 1E-12);
        assertEquals(new Vector3d(initial).mul(3), EnemyWeaponGeometry.advanceSpawn(new Vector3d(), initial));
    }

    @Test void backwardLaunchAdvanceCannotReenterTheCurrentHull() {
        var initial = new Vector3d(0,0,-3); // Geometric safety still applies to any backwards-pointing launch vector.
        var start = new Vector3d(0,0,33.5);
        var spawn = EnemyWeaponGeometry.advanceSpawn(start, initial, new Vector3d(-32), new Vector3d(32));
        assertTrue(spawn.z < -32);
        assertTrue(spawn.distance(start) >= initial.length() * 3);
    }

    @Test void transverseAndOppositeInheritedVelocitiesOnlyAddTheirMagnitude() {
        // Even a faster backward-moving ship must not reverse the target-directed projectile.
        for (var inherited : new Vector3d[] {new Vector3d(3,4,0), new Vector3d(0,0,-10),
                new Vector3d(0,-6,0), new Vector3d(0,0,4)}) {
            assertEquals(new Vector3d(0,0,7 + inherited.length()),
                    EnemyWeaponGeometry.initialVelocity(new Vector3d(0,0,7), inherited));
        }
    }

    @Test void expectedVectorIsMeasuredFromEachActualMuzzleRatherThanTheCoreOrMountAxis() {
        var aim = new Vector3d(54428.987, -8968.925, 338.728);
        for (var muzzle : new Vector3d[] {new Vector3d(54240,-9064,260), new Vector3d(54240,-9044,290)}) {
            var direction = EnemyWeaponGeometry.aimedFiringDirection(muzzle, aim);
            assertEquals(1, direction.dot(new Vector3d(aim).sub(muzzle).normalize()), 1E-12);
        }
    }

    @Test void lateralStructureVelocityCannotDeflectAnOtherwiseCorrectlyAimedRound() {
        var muzzle = new Vector3d(54240, -9064, 260);
        var aim = new Vector3d(54428.987, -8968.925, 338.728);
        var inherited = new Vector3d(-2, 1.5, 2);
        var firing = EnemyWeaponGeometry.aimedFiringDirection(muzzle, aim).mul(7);
        var combined = EnemyWeaponGeometry.initialVelocity(firing, inherited);
        assertEquals(7 + inherited.length(), combined.length(), 1E-12);
        assertEquals(7, firing.length(), 1E-12, "The aimed firing vector must preserve the configured launch speed");
        assertEquals(1, combined.normalize().dot(new Vector3d(aim).sub(muzzle).normalize()), 1E-12,
                "Inheriting only speed magnitude must preserve target-directed firing");
    }

    @Test void eachBurstRoundCanFollowTheTargetsNewPosition() {
        var muzzle = new Vector3d(0, -9000, 0);
        var first = EnemyWeaponGeometry.aimedFiringDirection(muzzle, new Vector3d(100,-9000,0));
        var next = EnemyWeaponGeometry.aimedFiringDirection(muzzle, new Vector3d(0,-8900,100));
        assertEquals(0, first.dot(next), 1E-12);
        assertNull(EnemyWeaponGeometry.aimedFiringDirection(muzzle, muzzle));
        assertNull(EnemyWeaponGeometry.aimedFiringDirection(muzzle, new Vector3d(Double.NaN)));
    }

    @Test void stationaryStructureStillAdvancesByThreeTicksOfFiringSpeed() {
        assertEquals(new Vector3d(0,0,22.5), EnemyWeaponGeometry.advanceSpawn(new Vector3d(0,0,1.5),
                EnemyWeaponGeometry.initialVelocity(new Vector3d(0,0,7), new Vector3d())));
    }

    @Test void muzzleClearsTheHullInEveryHorizontalMountingDirection() {
        for (var direction : new Vector3d[]{new Vector3d(1,0,0),new Vector3d(-1,0,0),
                new Vector3d(0,0,1),new Vector3d(0,0,-1)}) {
            assertEquals(33.5, EnemyWeaponGeometry.muzzleDistance(new Vector3d(), direction,
                    new Vector3d(-32), new Vector3d(32), 1.5), 1E-8);
        }
    }
}
