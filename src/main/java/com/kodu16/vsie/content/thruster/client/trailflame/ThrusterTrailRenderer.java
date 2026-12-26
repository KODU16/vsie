package com.kodu16.vsie.content.thruster.client.trailflame;

import com.kodu16.vsie.content.thruster.AbstractThrusterBlockEntity;
import com.kodu16.vsie.foundation.translucentbeamrendertype;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;

public final class ThrusterTrailRenderer {
    private static final int SEGMENTS = 6;
    private static final int SMOOTH_STEPS = 3;
    private static final int FULL_BRIGHT = 0xA000A0;
    private static final float M_2PI = (float) (Math.PI * 2);
    private static final float TRAIL_R = 0.35F;
    private static final float TRAIL_G = 0.55F;
    private static final float TRAIL_B = 0.75F;
    private static final int TAIL_CONE_VERTICES = 10;
    private static final int FRONT_FADE_VERTICES = 3;
    private static final int END_FADE_VERTICES = 10;
    private static final int DIRECTION_GUIDE_POINTS = 3;
    private static final RenderType TRAIL_RENDER_TYPE = translucentbeamrendertype.SOLID_TRANSLUCENT_BEAM;

    private ThrusterTrailRenderer() {
    }
    private record TrailPoint(Vec3 position, float timeAlpha, int segment) {
        TrailPoint(Vec3 position, float timeAlpha) { this(position, timeAlpha, 0); }
        TrailPoint interpolate(TrailPoint other, double fraction) {
            return new TrailPoint(position.lerp(other.position, fraction),
                    (float) (timeAlpha + (other.timeAlpha - timeAlpha) * fraction), segment);
        }
    }

    public static void render(PoseStack poseStack, AbstractThrusterBlockEntity thruster, MultiBufferSource bufferSource) {
        render(poseStack, thruster, bufferSource, SEGMENTS, trailRadius(thruster), TRAIL_R, TRAIL_G, TRAIL_B, Double.POSITIVE_INFINITY);
    }

    // Enemy propulsion shares history, interpolation and buffering, changing only its section, color and length cap.
    public static void render(PoseStack poseStack, AbstractThrusterBlockEntity thruster, MultiBufferSource bufferSource,
                              int sides, float radius, float red, float green, float blue, double maxLength) {
        render(poseStack, thruster, bufferSource, sides, radius, red, green, blue, maxLength, 0);
    }

    public static void render(PoseStack poseStack, AbstractThrusterBlockEntity thruster, MultiBufferSource bufferSource,
                              int sides, float radius, float red, float green, float blue, double maxLength, float partialTick) {
        // Copied neighbor previews must not advance the real ship's position-keyed trail history.
        if (com.kodu16.vsie.content.worldobj.WorldObjPreviewScope.active()) return;
        List<Vec3> worldPoints = thruster.getTrailVerticesSnapshot();
        if (!thruster.shouldRenderTrail() || worldPoints.isEmpty()) {
            return;
        }
        float alpha = thruster.getTrailAlpha();
        boolean enemy = "enemy".equals(thruster.getthrustertype());

        var alphas = thruster.getTrailVertexAlphas(partialTick);
        List<TrailPoint> trailPath;
        if (enemy) {
            // Emitted points stay fixed, and their age is the only limit on the length of the wake.
            trailPath = new ArrayList<>(worldPoints.size());
            var segments = thruster.getTrailVertexSegments();
            for (int i = 0; i < worldPoints.size(); i++)
                trailPath.add(new TrailPoint(worldPoints.get(i), alphas.get(i), segments.get(i)));
        } else {
            trailPath = buildTrailPath(worldPoints, alphas, thruster.getTrailRenderWorldPosition(),
                    thruster.getTrailWorldOffset(), thruster.hasLiveTrailHead());
        }
        List<TrailPoint> smoothedWorldPoints = enemy ? trailPath : smoothTrail(trailPath);
        if (!enemy && Double.isFinite(maxLength)) smoothedWorldPoints = TrailLengthLimit.clipFromEnd(
                smoothedWorldPoints, maxLength, (a, b) -> a.position.distanceTo(b.position), TrailPoint::interpolate);
        // Short square exhausts need interior rings before both zero-alpha ends are evaluated.
        if (!enemy && sides == 4) smoothedWorldPoints = TrailLengthLimit.refineForFade(smoothedWorldPoints, TrailPoint::interpolate);
        if (smoothedWorldPoints.size() < 2) {
            return;
        }

        // LevelRenderer already installs camera rotation in the global model-view matrix.
        // World history is therefore submitted directly in camera-relative space, outside the BE's plot pose.
        Matrix4f pose = enemy ? new Matrix4f() : poseStack.last().pose();
        Matrix3f normal = enemy ? new Matrix3f() : poseStack.last().normal();
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        List<Vector3f> localPoints = toLocalPoints(smoothedWorldPoints.stream().map(TrailPoint::position).toList(), camera);
        if (enemy) {
            // A camera-facing wake needs one quad per frame segment, keeping dense immutable history inexpensive.
            renderWakeRibbon(bufferSource.getBuffer(translucentbeamrendertype.ENEMY_WAKE), localPoints,
                    smoothedWorldPoints, thruster.getflamewidth(), alpha, red, green, blue);
            return;
        }
        if (!enemy) {
            // Ordinary thrusters retain their original local-radius and non-unit ship-scale behavior.
            Matrix4f inversePose = new Matrix4f(pose).invert();
            for (var point : localPoints) inversePose.transformPosition(point);
        }
        RenderType type = enemy ? translucentbeamrendertype.ENEMY_WAKE : TRAIL_RENDER_TYPE;
        renderTube(bufferSource.getBuffer(type), pose, normal, localPoints, radius, alpha,
                trailPath.size(), sides, red, green, blue, smoothedWorldPoints, enemy);
    }

    private static List<TrailPoint> buildTrailPath(List<Vec3> worldPoints, List<Float> alphas,
                                                   Vec3 renderHead, Vec3 trailOffset, boolean liveHead) {
        List<TrailPoint> path = new ArrayList<>(worldPoints.size() + DIRECTION_GUIDE_POINTS);
        for (int i = 0; i < worldPoints.size(); i++)
            path.add(new TrailPoint(worldPoints.get(i), i < alphas.size() ? alphas.get(i) : 1));
        if (path.isEmpty()) {
            return path;
        }

        // Function: replace the next-tick logical sample with the engine's current interpolated render position.
        // Stopped engines retain the emitted path without drawing a fresh line to the moving nozzle.
        if (!liveHead) return path;
        float headAlpha = path.getLast().timeAlpha;
        path.set(path.size() - 1, new TrailPoint(renderHead, headAlpha));
        if (trailOffset.lengthSqr() <= 1.0E-6D) {
            return path;
        }
        // Function: generated head points follow the live nozzle direction while older points stay at recorded world vertices.
        for (int i = 1; i <= DIRECTION_GUIDE_POINTS; i++) {
            double step = i / (double) DIRECTION_GUIDE_POINTS;
            path.add(new TrailPoint(renderHead.add(trailOffset.scale(step)), headAlpha));
        }
        return path;
    }

    private static void renderWakeRibbon(VertexConsumer consumer, List<Vector3f> points, List<TrailPoint> samples,
                                          float physicalRadius, float alpha, float red, float green, float blue) {
        var client = Minecraft.getInstance();
        var view = com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix();
        double projection = Math.abs(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix().m11());
        int height = client.getWindow().getHeight();
        Vector3f previous = new Vector3f(), side = new Vector3f(), a = new Vector3f(), b = new Vector3f();
        boolean joined = false;
        for (int i = 0; i + 1 < points.size(); i++) {
            var from = points.get(i); var to = points.get(i + 1);
            var first = samples.get(i); var last = samples.get(i + 1);
            if (first.segment != last.segment || from.distanceSquared(to) <= 1E-10f) { joined = false; continue; }
            float r0 = EnemyTrailVisibility.radius(physicalRadius, from.length(), projection, height);
            float r1 = EnemyTrailVisibility.radius(physicalRadius, to.length(), projection, height);
            double d0 = -(view.m02() * from.x + view.m12() * from.y + view.m22() * from.z + view.m32());
            double d1 = -(view.m02() * to.x + view.m12() * to.y + view.m22() * to.z + view.m32());
            var clip = TrailRibbonGeometry.clipNear(d0, d1, .05 + Math.max(r0, r1));
            if (clip == null) { joined = false; continue; }
            a.set(from).lerp(to, (float) clip.start()); b.set(from).lerp(to, (float) clip.end());
            if (clip.start() > 0) joined = false;
            TrailRibbonGeometry.side(a, b, joined ? previous : null, side);
            Vector3fc startSide = joined ? previous : side;
            float width0 = (float) (r0 + (r1 - r0) * clip.start());
            float width1 = (float) (r0 + (r1 - r0) * clip.end());
            float opacity0 = alpha * (float) (first.timeAlpha + (last.timeAlpha - first.timeAlpha) * clip.start());
            float opacity1 = alpha * (float) (first.timeAlpha + (last.timeAlpha - first.timeAlpha) * clip.end());
            ribbonVertex(consumer, a, startSide, width0, opacity0, red, green, blue);
            ribbonVertex(consumer, a, startSide, -width0, opacity0, red, green, blue);
            ribbonVertex(consumer, b, side, -width1, opacity1, red, green, blue);
            ribbonVertex(consumer, b, side, width1, opacity1, red, green, blue);
            previous.set(side); joined = clip.end() == 1;
        }
    }

    private static void ribbonVertex(VertexConsumer consumer, Vector3fc center, Vector3fc side, float radius,
                                      float alpha, float red, float green, float blue) {
        consumer.addVertex(center.x() + side.x() * radius, center.y() + side.y() * radius,
                center.z() + side.z() * radius).setColor(red, green, blue, alpha).setNormal(0, 1, 0);
    }

    private static List<TrailPoint> smoothTrail(List<TrailPoint> points) {
        List<TrailPoint> smoothed = new ArrayList<>();
        if (points.isEmpty()) {
            return smoothed;
        }

        for (int i = 0; i < points.size() - 1; i++) {
            TrailPoint p0 = points.get(Math.max(0, i - 1));
            TrailPoint p1 = points.get(i);
            TrailPoint p2 = points.get(i + 1);
            TrailPoint p3 = points.get(Math.min(points.size() - 1, i + 2));
            for (int step = 0; step < SMOOTH_STEPS; step++) {
                float t = step / (float) SMOOTH_STEPS;
                smoothed.add(new TrailPoint(catmullRom(p0.position, p1.position, p2.position, p3.position, t),
                        p1.timeAlpha + (p2.timeAlpha - p1.timeAlpha) * t));
            }
        }
        smoothed.add(points.get(points.size() - 1));
        return smoothed;
    }

    private static Vec3 catmullRom(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, float t) {
        double x = TrailInterpolation.catmullRomClamped(p0.x, p1.x, p2.x, p3.x, t);
        double y = TrailInterpolation.catmullRomClamped(p0.y, p1.y, p2.y, p3.y, t);
        double z = TrailInterpolation.catmullRomClamped(p0.z, p1.z, p2.z, p3.z, t);
        return new Vec3(x, y, z);
    }

    private static List<Vector3f> toLocalPoints(List<Vec3> worldPoints, Vec3 camera) {
        List<Vector3f> localPoints = new ArrayList<>(worldPoints.size());
        var origin = new org.joml.Vector3d(camera.x, camera.y, camera.z);
        for (Vec3 worldPoint : worldPoints) {
            localPoints.add(TrailRenderSpace.point(new org.joml.Vector3d(worldPoint.x, worldPoint.y, worldPoint.z), origin));
        }
        return localPoints;
    }

    private static void renderTube(VertexConsumer vc, Matrix4f pose, Matrix3f normal, List<Vector3f> points,
                                   float radius, float alpha, int sourcePointCount,
                                   int sides, float red, float green, float blue, List<TrailPoint> agePoints, boolean enemy) {
        int lastIndex = points.size() - 1;
        Vector3f previousRight = null;
        Vector3f previousUp = null;
        for (int i = 0; i < lastIndex; i++) {
            Vector3f current = points.get(i);
            Vector3f next = points.get(i + 1);
            Vector3f axis = new Vector3f(next).sub(current);
            if (axis.lengthSquared() <= 1.0E-6F) {
                continue;
            }
            axis.normalize();
            Vector3f reference = Math.abs(axis.y()) < 0.95F ? new Vector3f(0.0F, 1.0F, 0.0F) : new Vector3f(1.0F, 0.0F, 0.0F);
            Vector3f right = new Vector3f(axis).cross(reference).normalize();
            Vector3f up = new Vector3f(right).cross(axis).normalize();
            // A square exhaust retains the nozzle's exact side length; brightness alone fades at its ends.
            float startRadius = sides == 4 ? radius : radiusAt(i / (float) lastIndex, radius, sourcePointCount);
            float endRadius = sides == 4 ? radius : radiusAt((i + 1) / (float) lastIndex, radius, sourcePointCount);
            float startFade = enemy ? 1 : sides == 4 ? EnemyTrailVisibility.spatialOpacity(i / (float) lastIndex)
                    : alphaAt(i / (float) lastIndex, 1, sourcePointCount);
            float endFade = enemy ? 1 : sides == 4 ? EnemyTrailVisibility.spatialOpacity((i + 1) / (float) lastIndex)
                    : alphaAt((i + 1) / (float) lastIndex, 1, sourcePointCount);
            float startAlpha = alpha * startFade * agePoints.get(i).timeAlpha;
            float endAlpha = alpha * endFade * agePoints.get(i + 1).timeAlpha;

            for (int seg = 0; seg < sides; seg++) {
                float angleOffset = sides == 4 ? M_2PI / 8 : 0;
                float cornerRadius = sides == 4 ? (float) Math.sqrt(2) : 1;
                float angle1 = seg / (float) sides * M_2PI + angleOffset;
                float angle2 = (seg + 1) / (float) sides * M_2PI + angleOffset;
                float r1 = startRadius * cornerRadius, r2 = endRadius * cornerRadius;
                // Reuse the prior end ring at joins so turns do not open cracks between quads.
                Vector3f startRight = previousRight == null ? right : previousRight;
                Vector3f startUp = previousUp == null ? up : previousUp;
                Vector3f a = ringPoint(current, startRight, startUp, r1, angle1);
                Vector3f b = ringPoint(current, startRight, startUp, r1, angle2);
                Vector3f c = ringPoint(next, right, up, r2, angle2);
                Vector3f d = ringPoint(next, right, up, r2, angle1);
                vertex(vc, pose, normal, a, startAlpha, red, green, blue);
                vertex(vc, pose, normal, b, startAlpha, red, green, blue);
                vertex(vc, pose, normal, c, endAlpha, red, green, blue);
                vertex(vc, pose, normal, d, endAlpha, red, green, blue);
            }
            if (enemy) {
                previousRight = right;
                previousUp = up;
            }
        }
    }

    private static float radiusAt(float t, float radius, int sourcePointCount) {
        // Function: the far trail end tapers across source vertices with a curved side profile.
        float maxIndex = Math.max(1.0F, sourcePointCount - 1.0F);
        float sourceIndex = t * maxIndex;
        if (sourceIndex <= 0.0F) {
            return 0.0F;
        }
        if (sourceIndex < TAIL_CONE_VERTICES) {
            float blend = sourceIndex / TAIL_CONE_VERTICES;
            float curvedBlend = 1.0F - (float) Math.cos(blend * M_2PI * 0.25F);
            return radius * curvedBlend;
        }
        return radius;
    }

    private static float alphaAt(float t, float baseAlpha, int sourcePointCount) {
        // Function: both ends of the retained world trail fade to invisible regardless of throttle alpha.
        float maxIndex = Math.max(1.0F, sourcePointCount - 1.0F);
        float sourceIndex = t * maxIndex;
        float startFade = Math.min(1.0F, sourceIndex / FRONT_FADE_VERTICES);
        float endFade = Math.min(1.0F, (maxIndex - sourceIndex) / END_FADE_VERTICES);
        return baseAlpha * startFade * endFade;
    }

    private static Vector3f ringPoint(Vector3f center, Vector3f right, Vector3f up, float radius, float angle) {
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);
        return new Vector3f(center)
                .add(new Vector3f(right).mul(cos * radius))
                .add(new Vector3f(up).mul(sin * radius));
    }

    private static float trailRadius(AbstractThrusterBlockEntity thruster) {
        return switch (thruster.getthrustertype()) {
            case "basic_vector" -> 0.25F * 0.5F;
            case "basic" -> 0.5F * 0.5F;
            case "medium" -> 1.5F * 0.5F;
            case "large" -> 2.5F * 0.5F;
            default -> Math.max(0.0F, thruster.getflamewidth());
        };
    }

    private static void vertex(VertexConsumer vc, Matrix4f pose, Matrix3f normal, Vector3f point, float alpha,
                               float red, float green, float blue) {
        vc.addVertex(pose, point.x(), point.y(), point.z())
                .setColor(red, green, blue, alpha)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(0f, 1f, 0f);
    }
}
