package com.kodu16.vsie.content.thruster.client.trailflame;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Exercise the actual clipping and join math without creating a game or graphics context. */
class TrailRibbonGeometryTest {
    @Test void clipsCameraCrossingsAndRejectsGeometryBehindTheCamera() {
        assertNull(TrailRibbonGeometry.clipNear(-10, -.1, .2));
        var outgoing = TrailRibbonGeometry.clipNear(-1, 3, .2);
        assertEquals(.3, outgoing.start(), 1E-6);
        assertEquals(1, outgoing.end());
        var incoming = TrailRibbonGeometry.clipNear(3, -1, .2);
        assertEquals(0, incoming.start());
        assertEquals(.7, incoming.end(), 1E-6);
    }

    @Test void endOnSegmentsKeepAFinitePerpendicularSide() {
        var side = TrailRibbonGeometry.side(new Vector3f(0, 0, -10),
                new Vector3f(0, 0, -20), null, new Vector3f());
        assertEquals(1, side.length(), 1E-6);
        assertEquals(0, side.z, 1E-6);
        var next = TrailRibbonGeometry.side(new Vector3f(0, 0, -20),
                new Vector3f(0, 0, -30), side, new Vector3f());
        assertEquals(1, side.dot(next), 1E-6);
    }

    @Test void turnsDoNotFlipThePreviousJoinOrMutateEmittedPoints() {
        var a = new Vector3f(2, 1, -20);
        var b = new Vector3f(3, 2, -21);
        var aCopy = new Vector3f(a); var bCopy = new Vector3f(b);
        var side = TrailRibbonGeometry.side(a, b, null, new Vector3f());
        var next = TrailRibbonGeometry.side(b, new Vector3f(2, 3, -22), side, new Vector3f());
        assertTrue(side.dot(next) >= 0);
        assertEquals(aCopy, a);
        assertEquals(bCopy, b);
    }
}
