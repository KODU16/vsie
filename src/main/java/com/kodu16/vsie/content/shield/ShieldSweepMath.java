package com.kodu16.vsie.content.shield;

/** Double-precision one-tick entry prediction, without Minecraft/Photon initialization. */
public final class ShieldSweepMath {
    private ShieldSweepMath() {}
    public record Contact(double fraction,double x,double y,double z,double nx,double ny,double nz) {}
    public static Contact predict(double px,double py,double pz,double vx,double vy,double vz,
                                   double cx,double cy,double cz,double cvx,double cvy,double cvz,double radius) {
        double x=px-cx,y=py-cy,z=pz-cz,dx=vx-cvx,dy=vy-cvy,dz=vz-cvz;
        double speed=dx*dx+dy*dy+dz*dz,dot=x*dx+y*dy+z*dz;
        // Acute motion towards the center means dot(relativeVelocity,position-center)<0; no speed/angle cutoff.
        if (!(radius>0) || !Double.isFinite(radius) || !(speed>0) || !Double.isFinite(speed)
                || !(dot<0) || !Double.isFinite(dot)) return null;
        if (Math.min(x,x+dx)>radius || Math.max(x,x+dx)<-radius
                || Math.min(y,y+dy)>radius || Math.max(y,y+dy)<-radius
                || Math.min(z,z+dz)>radius || Math.max(z,z+dz)<-radius) return null;
        double c=x*x+y*y+z*z-radius*radius;
        double discriminant=Math.fma(-speed,c,dot*dot);
        if (!(discriminant>=0) || !Double.isFinite(discriminant)) return null;
        // Stable entry root, avoiding cancellation for distant, fast projectiles.
        double t=c/(-dot+Math.sqrt(discriminant));
        if (t>1 || !Double.isFinite(t)) return null;
        double nx=(x+dx*t)/radius,ny=(y+dy*t)/radius,nz=(z+dz*t)/radius;
        if (t<0) {
            // Catch already-inside incoming rounds now; back-project along their path rather than a radial shortcut.
            return new Contact(0,cx+nx*radius,cy+ny*radius,cz+nz*radius,nx,ny,nz);
        }
        return new Contact(t,px+vx*t,py+vy*t,pz+vz*t,nx,ny,nz);
    }
}
