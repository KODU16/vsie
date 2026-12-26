package com.kodu16.vsie.foundation.projectile;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

/** Contact position is derived from the full double-precision segment, not a tick or coarse-cell boundary. */
class BlockContactPrecisionTest {
    @Test void everySpeedThrough1500AndExtremeSpeedsHaveTheSameExactFaceContact() {
        for (double offset : new double[]{0,30000000,-30000000}) {
            for (int speed=1;speed<=1500;speed++) assertContact(speed,offset);
            for (int speed : new int[]{3000,12000,1000000}) assertContact(speed,offset);
        }
    }

    private void assertContact(int speed,double offset) {
        double face=offset+13,start=face-speed/40.0,end=face+speed/40.0;
        double t=SegmentHitMath.forwardEntry(start,80.5,.5,end,80.5,.5,face,80,0,face+1,81,1);
        assertEquals(face,start+(end-start)*t,1E-8,"speed="+speed+", offset="+offset);
        Vector3d from=new Vector3d(face,80.5,.5),velocity=new Vector3d(speed/20.0,0,0);
        assertEquals(face+speed/20.0*10,PenetrationPath.end(from,velocity,10).x,1E-8);
    }

    @Test void outgoingSharedFaceRejectsTheRearBlockWithoutShiftingContact() {
        assertTrue(Double.isNaN(SegmentHitMath.forwardEntry(100,.5,.5,40,.5,.5,100,0,0,101,1,1)));
        assertEquals(0,SegmentHitMath.forwardEntry(100,.5,.5,40,.5,.5,99,0,0,100,1,1));
        assertTrue(Double.isNaN(SegmentHitMath.forwardEntry(100,.5,.5,160,.5,.5,99,0,0,100,1,1)));
        assertEquals(0,SegmentHitMath.forwardEntry(100,.5,.5,160,.5,.5,100,0,0,101,1,1));
    }

    @Test void sableContactDoesNotInheritVanillaOneThousandthSegmentNudge() throws Exception {
        // VoxelShape.clip samples start + delta * .001 and can report that sampled point as an inside hit.
        for (double step : new double[]{1,50,60,75,600}) {
            double start=100-step*.0005,end=start+step;
            assertTrue(start+step*.001>100);
            double t=SegmentHitMath.forwardEntry(start,.5,.5,end,.5,.5,100,0,0,101,1,1);
            assertEquals(100,start+(end-start)*t,1E-10);
        }
        String manager=Files.readString(Path.of("src/main/java/com/kodu16/vsie/foundation/projectile/ProjectileFlightManager.java"));
        assertTrue(manager.contains("refineSableContact(level,from,to,shipHit)"));
        assertTrue(manager.contains("worldFrom.lerp(worldTo,fraction)"));
    }

    @Test void loadedTerrainRefinementAndBatchDamageDoNotUseCoarseContactsOrExplosions() throws Exception {
        Path root=Path.of("src/main/java/com/kodu16/vsie/foundation/projectile");
        String cache=Files.readString(root.resolve("TerrainCollisionCache.java"));
        assertTrue(cache.contains("if (refined[0] != null) return refined[0]"));
        assertTrue(cache.contains("SegmentHitMath.forwardEntry(from.x,from.y,from.z,to.x,to.y,to.z"));
        String damage=Files.readString(root.resolve("PenetrationBlockDamage.java"));
        assertTrue(damage.contains("pose.transformPositionInverse(from,new Vector3d())"));
        assertTrue(damage.contains("pose.transformPositionInverse(to,new Vector3d())"));
        assertTrue(damage.contains("DroplessImpactScope.enter()"));
        assertTrue(damage.contains("TerrainCollisionCache.batchEdits(level)"));
        assertFalse(damage.contains(".explode("));
        assertFalse(damage.contains(".destroyBlock("));
        assertFalse(damage.contains(".levelEvent("));
        assertTrue(damage.contains("getChunkNow"));
        assertFalse(damage.contains(".getChunk("));
        // Batch edits now deduplicate invalidation before the live chunk is resampled.
        int batch=cache.indexOf("if (cache.editBatchDepth > 0 && !cache.editedChunks.add(key)) return;");
        int invalidate=cache.indexOf("cache.invalidate(key);",batch);
        assertTrue(batch>=0 && invalidate>batch);
        assertTrue(cache.contains("if (--cache.editBatchDepth == 0) cache.editedChunks.clear();"));
    }
}
