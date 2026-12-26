package com.kodu16.vsie.content.shield;

import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Predictive shield geometry, including complete one-tick crossings and moving ship centers. */
class ShieldSweepMathTest {
    @Test void gravityAndDragCanTurnAnInitiallyMissingThrowIntoAnIncomingHit() {
        // Vanilla throws/arrows move with current velocity, then apply drag and gravity for the next tick.
        for (double gravity : new double[]{.03,.05,.07}) for (double drag : new double[]{.99,.8}) {
            double x=12,y=12,vx=drag>.9 ? -.1 : -.7,vy=1;
            assertNull(hit(x,y,0,vx,vy,0,10));
            ShieldSweepMath.Contact contact=null;
            for (int tick=0;tick<600 && contact==null;tick++) {
                contact=hit(x,y,0,vx,vy,0,10);
                if (contact==null) { x+=vx; y+=vy; vx*=drag; vy=vy*drag-gravity; }
            }
            assertNotNull(contact,"gravity="+gravity+", drag="+drag);
            assertEquals(10,Math.hypot(contact.x(),contact.y()),1E-9);
        }
    }
    @Test void laterCurveSegmentsCanEnterEvenWhenTheOriginalDirectionMisses() {
        // A tangent leg misses; steering at the next tick turns the same projectile towards the shield.
        assertNull(hit(12,12,0,0,-4,0,10));
        var contact=hit(12,8,0,-12,-8,0,10);
        assertNotNull(contact);
        assertEquals(10,Math.hypot(contact.x(),contact.y()),1E-10);
        // After a complete crossing the current direction is outward; the traversed leg still entered.
        assertNull(hit(-20,0,0,-32,0,0,10));
        assertNotNull(hit(12,8,0,-32,-8,0,10));
    }
    private ShieldSweepMath.Contact hit(double x,double y,double z,double vx,double vy,double vz,double r) {
        return ShieldSweepMath.predict(x,y,z,vx,vy,vz,0,0,0,0,0,0,r);
    }
    @Test void fullCrossingIsInterceptedBeforeBothEndpointsCanMissTheSphere() {
        var hit=hit(100,0,0,-300,0,0,10);
        assertNotNull(hit);
        assertEquals(.3,hit.fraction(),1E-12);
        assertEquals(10,hit.x(),1E-12);
        assertEquals(1,hit.nx(),1E-12);
        assertEquals(1,hit(100,0,0,-90,0,0,10).fraction(),1E-12);
        assertNull(hit(100,0,0,-89,0,0,10));
    }
    @Test void finishedTickForecastCatchesTheNextFullCrossingOfASmallShield() {
        // At the end of tick N, the round remains far outside; tick N+1 would pass through the entire shield.
        double position = 100, velocity = -40, radius = 3;
        assertNull(hit(position, 0, 0, velocity, 0, 0, radius));
        position += velocity;
        assertNull(hit(position, 0, 0, velocity, 0, 0, radius));
        position += velocity;
        var forecast = hit(position, 0, 0, velocity, 0, 0, radius);
        assertNotNull(forecast);
        assertTrue(position > radius);
        assertTrue(position + velocity < -radius);
        assertEquals(3, forecast.x(), 1E-12);
        assertEquals(17.0 / 40, forecast.fraction(), 1E-12);
    }
    @Test void fastestShellForecastKeepsTheExactMovingSurfaceAndDoesNotEnlargeTheShield() {
        var contact = ShieldSweepMath.predict(40, 0, 0, -75, 0, 0, 0, 0, 0, 2, 0, 0, .25);
        assertNotNull(contact);
        assertEquals(.25, contact.x() - 2 * contact.fraction(), 1E-10);
        // One-tick anticipation must still reject a fast flyby just outside the true radius.
        assertNull(hit(40, .26, 0, -75, 0, 0, .25));
    }
    @Test void everyAcuteIncomingAngleAndLowSpeedRemainEligible() {
        assertNotNull(hit(10.0001,0,0,-.001,0,0,10));
        assertNull(hit(9,0,0,-1E-8,1,0,10));
        assertNotNull(hit(.011,0,0,-.002,0,0,.01));
        assertNull(hit(11,0,0,1,0,0,10));
        assertNull(hit(10,0,0,0,1,0,10));
        assertNull(hit(11,0,0,0,0,0,10));
        assertNull(hit(11,0,0,Double.NaN,0,0,10));
    }
    @Test void entitiesAlreadyInsideTheShieldAreNotIntercepted() {
        // This same geometric rule protects all internal entities without player, cargo or mod exceptions.
        assertNull(hit(5,3,0,-4,0,0,10));
        assertNull(hit(5,3,0,4,0,0,10));
        assertNull(hit(0,0,0,0,0,0,10));
    }
    @Test void relativeVelocityAndContactIncludeTheMovingShieldCenter() {
        var hit=ShieldSweepMath.predict(11,0,0,0,0,0,0,0,0,2,0,0,10);
        assertNotNull(hit);
        assertEquals(.5,hit.fraction(),1E-12);
        assertEquals(11,hit.x(),1E-12);
        assertEquals(10,hit.x()-2*hit.fraction(),1E-12);
        assertNull(ShieldSweepMath.predict(11,0,0,50,0,0,0,0,0,50,0,0,10));
    }
    @Test void exactSurfacePointsSurviveHighSpeedsDirectionsAndLargeCoordinates() {
        var random=new SplittableRandom(20261016);
        for (int i=0;i<5000;i++) {
            double r=random.nextDouble(.1,200),speed=random.nextDouble(.001,100000),t=random.nextDouble(.01,.99);
            double nx=random.nextDouble(-1,1),ny=random.nextDouble(-1,1),nz=random.nextDouble(-1,1);
            double length=Math.sqrt(nx*nx+ny*ny+nz*nz); nx/=length; ny/=length; nz/=length;
            double center=(i%2==0 ? 1 : -1)*30000000;
            var hit=ShieldSweepMath.predict(center+nx*(r+speed*t),ny*(r+speed*t),nz*(r+speed*t),
                    -nx*speed,-ny*speed,-nz*speed,center,0,0,0,0,0,r);
            assertNotNull(hit,"trial="+i);
            assertEquals(t,hit.fraction(),1E-5);
            double dx=hit.x()-center,dy=hit.y(),dz=hit.z();
            assertEquals(r,Math.sqrt(dx*dx+dy*dy+dz*dz),1E-5);
        }
    }
    @Test void distantMissesAreRejectedWithoutContactObjectsAcrossLargeProjectileLists() {
        for (int i=0;i<100000;i++) assertNull(hit(100000+i,10000,0,-1,0,0,100));
    }
}
