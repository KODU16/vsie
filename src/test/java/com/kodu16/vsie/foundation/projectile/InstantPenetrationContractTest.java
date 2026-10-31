package com.kodu16.vsie.foundation.projectile;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Checks the actual heavy/rail callbacks and flight manager, without running Minecraft. */
class InstantPenetrationContractTest {
    private String read(String path) throws Exception {
        return Files.readString(Path.of("src/main/java/com/kodu16/vsie",path));
    }

    @Test void blockContactImmediatelyEndsFlightAndConsumesDurationAsDistance() throws Exception {
        String heavy = read("content/bullet/entity/HeavyElectroMagnetBulletEntity.java");
        assertFalse(heavy.contains("piercingTicks++"));
        assertFalse(heavy.contains("protected void afterServerBulletMove"));
        assertTrue(heavy.contains("PenetrationBlockDamage.destroy"));
        String blockHit = heavy.substring(heavy.indexOf("protected void onHitBlock"),heavy.indexOf("protected int getMaxLifeTime"));
        assertTrue(blockHit.indexOf("this.discard()") < blockHit.indexOf("PenetrationBlockDamage.destroy"));
        assertTrue(blockHit.contains("result.getLocation()"));
        assertTrue(blockHit.contains("getDeltaMovement()"));
        assertTrue(blockHit.contains("getPiercingDurationTicks()"));
    }

    @Test void railSharesOneSweepWithoutRepeatedSphereDamage() throws Exception {
        String rail = read("content/bullet/entity/ElectroMagnetRailCannonBulletEntity.java");
        assertFalse(rail.contains("destroyBlocksInSphere"));
        assertFalse(rail.contains("afterServerBulletMove"));
        assertFalse(rail.contains("onHitBlock"));
        assertTrue(rail.contains("protected int getPiercingDurationTicks()"));
    }

    @Test void managedImpactCallbackUsesExactHitRatherThanTickStart() throws Exception {
        String manager = read("foundation/projectile/ProjectileFlightManager.java");
        String hit = manager.substring(manager.indexOf("private static void hit("),manager.indexOf("private static boolean tick("));
        assertTrue(hit.indexOf("flight.position = hit.getLocation()") < hit.indexOf("callback(flight)"));
        assertFalse(manager.contains("getBoolean(\"PiercingStarted\")"));
    }
}
