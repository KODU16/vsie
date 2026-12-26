package com.kodu16.vsie.content.shield;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Offline checks at the native/data-projectile and position-effect call sites. */
class ShieldPredictionContractTest {
    @Test void nativeMotionStaysLiveWithoutSpecialHandlingForAeroieMissiles() throws Exception {
        String manager=source("foundation/projectile/ProjectileFlightManager.java");
        assertFalse(manager.contains("interceptSteeredFlight"));
        assertFalse(manager.contains("ActiveShield"));
        String nativeIndex=source("content/shield/ShieldProjectileIndex.java");
        assertFalse(nativeIndex.contains("Entry(Entity entity,ShieldInterception.Motion motion)"));
        assertFalse(nativeIndex.contains("ShieldInterception.findRecentHit"));
        assertTrue(nativeIndex.indexOf("ShieldInterception.worldMotion(entry.entity)")>
                nativeIndex.indexOf("for (Entry entry : index.entries)"));
        String shield=source("content/shield/ShieldInterception.java");
        assertFalse(shield.contains("entity instanceof Projectile"));
        assertFalse(shield.contains("instanceof Snowball"));
    }
    private String source(String path) throws Exception {
        return Files.readString(Path.of("src/main/java/com/kodu16/vsie",path));
    }
    @Test void nativeAndManagedPathsBothPredictFromCurrentPosition() throws Exception {
        String shield=source("content/shield/ShieldInterception.java");
        assertFalse(shield.contains("MIN_PROJECTILE_SPEED = 0.25"));
        assertFalse(shield.contains("MIN_CURRENT_INWARD_DOT"));
        assertTrue(shield.contains("ShieldSweepMath.predict"));
        String manager=source("foundation/projectile/ProjectileFlightManager.java");
        assertFalse(manager.contains("findHit(flight.position.add(flight.velocity)"));
        String seat=source("content/controlseat/block/ControlSeatBlockEntity.java");
        assertTrue(seat.contains("ShieldProjectileIndex.intercept"));
    }
    @Test void worldPositionEffectsDoNotDependOnAnUnloadedAirBlock() throws Exception {
        String helper=source("utility/vsieFxHelper.java");
        assertFalse(helper.contains("new MovingBlockEffectExecutor"));
        assertTrue(helper.contains("new WorldPositionEffectExecutor"));
        String effect=source("foundation/client/WorldPositionEffectExecutor.java");
        assertTrue(effect.contains("extends FXEffectExecutor"));
        assertFalse(effect.contains("isLoaded("));
        assertFalse(effect.contains("getBlockState("));
        assertTrue(effect.contains("runtime.emmit(this,delay)"));
        assertTrue(effect.contains("new WeakHashMap<>"));
    }
    @Test void manyShieldsShareOneNativeSnapshotAndDoNotQueryAlongTheFlightRoute() throws Exception {
        String index=source("content/shield/ShieldProjectileIndex.java");
        assertEquals(1,index.split("level.getAllEntities\\(\\)",-1).length-1);
        assertTrue(index.contains("index.tick!=level.getGameTime()"));
        assertTrue(index.contains("ShieldInterception.isCandidate(entity)"));
        assertTrue(index.contains("if (entry.entity.isRemoved()) continue"));
        assertFalse(index.contains("getChunk("));
        assertFalse(index.contains("getBlockState("));
        assertTrue(index.contains("index.entries.clear()"));
        String generator=source("content/shield/ShieldGeneratorBlockEntity.java");
        assertFalse(generator.contains("level.getGameTime() % 2"));
    }
    @Test void everyEffectEntryUsesChunkIndependentExecution() throws Exception {
        String helper=source("utility/vsieFxHelper.java");
        assertFalse(helper.contains("new BlockEffectExecutor"));
        assertTrue(helper.contains("new WorldBlockEffectExecutor"));
        String block=source("foundation/client/WorldBlockEffectExecutor.java");
        assertTrue(block.contains("extends WorldPositionEffectExecutor"));
        assertTrue(block.contains("!level.isLoaded(pos)) return"));
        assertTrue(block.contains("runtime.destroy(forcedDeath)"));
        assertFalse(block.contains("getChunk("));
        String anchor=source("foundation/client/ProjectileVisualClient.java");
        assertTrue(anchor.contains("new Marker(EntityType.MARKER, level)"));
        assertTrue(anchor.contains("ClientTickEvent.Pre"));
    }
}
