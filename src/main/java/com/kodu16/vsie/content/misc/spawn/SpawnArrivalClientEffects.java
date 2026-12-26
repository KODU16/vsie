package com.kodu16.vsie.content.misc.spawn;

import com.kodu16.vsie.foundation.client.AeroIEEffectRenderPolicy;
import com.kodu16.vsie.network.fx.FxPositionS2CPacket;
import com.kodu16.vsie.vsie;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Draws the solid geometric core while Photon supplies the authored entry accents. */
@EventBusSubscriber(modid = vsie.ID, value = Dist.CLIENT)
public final class SpawnArrivalClientEffects {
    private static final ResourceLocation FRIENDLY_BEAM=ResourceLocation.fromNamespaceAndPath("vsie","spawn_entry_beam_friendly");
    private static final ResourceLocation ENEMY_BEAM=ResourceLocation.fromNamespaceAndPath("vsie","spawn_entry_beam_enemy");
    private static final ResourceLocation FRIENDLY_RING=ResourceLocation.fromNamespaceAndPath("vsie","spawn_entry_ring_friendly");
    private static final ResourceLocation ENEMY_RING=ResourceLocation.fromNamespaceAndPath("vsie","spawn_entry_ring_enemy");
    private static final int MAX_ACTIVE=32;
    private static final List<Entry> ACTIVE=new ArrayList<>();
    private static ClientLevel activeLevel;
    private record Entry(Vec3 position, Quaternionf rotation, float scale, boolean friendly, boolean beam, long startTick) { }
    private SpawnArrivalClientEffects() { }

    /** Each phase starts only on its own server packet; cancelled arrivals cannot create a ring. */
    public static boolean accept(ClientLevel level,FxPositionS2CPacket packet) {
        ResourceLocation id=packet.getFx();
        boolean friendly=id.equals(FRIENDLY_BEAM)||id.equals(FRIENDLY_RING);
        boolean beam=id.equals(FRIENDLY_BEAM)||id.equals(ENEMY_BEAM);
        if (!friendly && !beam && !id.equals(FRIENDLY_RING) && !id.equals(ENEMY_RING)) return false;
        observeLevel(level);
        if (ACTIVE.size()>=MAX_ACTIVE) ACTIVE.remove(0);
        ACTIVE.add(new Entry(new Vec3(packet.getX(),packet.getY(),packet.getZ()),packet.getRotation(),
                packet.getScale().x,friendly,beam,level.getGameTime()));
        return true;
    }

    private static void observeLevel(ClientLevel level) {
        if (activeLevel==level) return;
        ACTIVE.clear();
        activeLevel=level;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var level=Minecraft.getInstance().level;
        observeLevel(level);
        if (level!=null) ACTIVE.removeIf(entry -> level.getGameTime()-entry.startTick>=(entry.beam?40:24));
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc=Minecraft.getInstance();
        if (event.getCamera()!=mc.gameRenderer.getMainCamera()) return;
        observeLevel(mc.level);
        if (mc.level==null||ACTIVE.isEmpty()) return;
        var buffers=mc.renderBuffers().bufferSource();
        var vertices=buffers.getBuffer(RenderType.debugQuads());
        var camera=event.getCamera().getPosition();
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var entry:ACTIVE) {
            float age=mc.level.getGameTime()-entry.startTick+partial;
            if (age<0||age>=(entry.beam?40:24)) continue;
            float fade=age<58?1.0F:Math.max(0.0F,(64-age)/6.0F);
            float red=entry.friendly?0.52F:0.75F;
            float green=entry.friendly?0.82F:0.10F;
            float blue=entry.friendly?1.0F:0.10F;
            Vec3 relative=entry.position.subtract(camera);
            PoseStack pose=event.getPoseStack();
            pose.pushPose();
            try {
                pose.translate(relative.x,relative.y,relative.z);
                pose.mulPose(entry.rotation);
                pose.scale(entry.scale,entry.scale,entry.scale);
                Matrix4f matrix=pose.last().pose();
                if (entry.beam) drawBeam(vertices,matrix,age,entry.scale,red,green,blue,fade);
                else drawRing(vertices,matrix,age,entry.scale,red,green,blue,fade);
            } finally { pose.popPose(); }
        }
        AeroIEEffectRenderPolicy.renderUnlimited(com.kodu16.vsie.foundation.client.AeroIEPhotonRenderState.INSTANCE,
                () -> buffers.endBatch(RenderType.debugQuads()));
    }

    private static void drawBeam(VertexConsumer out,Matrix4f m,float age,float scale,
                                 float r,float g,float b,float fade) {
        if (age>=40) return;
        float progress=Math.min(1.0F,age/4.0F);
        if (progress<=0.0001F) return; // A zero-length rod has no valid normal.
        float z0=-5.0F,z1=z0+10.0F*progress;
        // A 10:1 triangular pyramid, clipped 10% at both ends; its three side edges stay separate.
        float bottomRadius=0.57735027F,topRadius=0.05773503F;
        float t=progress;
        float radius=bottomRadius+(topRadius-bottomRadius)*t;
        float[][] base={{bottomRadius,0},{-bottomRadius*0.5F,bottomRadius*0.8660254F},
                {-bottomRadius*0.5F,-bottomRadius*0.8660254F}};
        float[][] tip={{radius,0},{-radius*0.5F,radius*0.8660254F},{-radius*0.5F,-radius*0.8660254F}};
        float alpha=fade;
        for(int i=0;i<3;i++) rod(out,m,new Vector3f(base[i][0],base[i][1],z0),
                new Vector3f(tip[i][0],tip[i][1],z1),0.25F,r,g,b,alpha,6);
    }

    private static void drawRing(VertexConsumer out,Matrix4f m,float age,float scale,
                                 float r,float g,float b,float fade) {
        float ringAge=age;
        float expand=Math.min(1.0F,ringAge/8.0F);
        float radius=5.0F*expand;
        float alpha=fade*Math.max(0.0F,1.0F-Math.max(0.0F,ringAge-8.0F)/12.0F);
        if (radius<=0.001F||alpha<=0.001F) return;
        int sectors=64;
        float inner=Math.max(0.0F,radius-0.25F),outer=radius+0.25F;
        for(int i=0;i<sectors;i++) {
            double a=i*Math.PI*2/sectors,beta=(i+1)*Math.PI*2/sectors;
            vertex(out,m,(float)Math.cos(a)*inner,(float)Math.sin(a)*inner,0,r,g,b,alpha);
            vertex(out,m,(float)Math.cos(a)*outer,(float)Math.sin(a)*outer,0,r,g,b,alpha);
            vertex(out,m,(float)Math.cos(beta)*outer,(float)Math.sin(beta)*outer,0,r,g,b,alpha);
            vertex(out,m,(float)Math.cos(beta)*inner,(float)Math.sin(beta)*inner,0,r,g,b,alpha);
        }
    }

    private static void rod(VertexConsumer out,Matrix4f m,Vector3f from,Vector3f to,float radius,
                            float r,float g,float b,float alpha,int sides) {
        Vector3f axis=new Vector3f(to).sub(from).normalize();
        Vector3f ref=Math.abs(axis.z)<0.9F?new Vector3f(0,0,1):new Vector3f(0,1,0);
        Vector3f u=axis.cross(ref,new Vector3f()).normalize();
        Vector3f v=axis.cross(u,new Vector3f()).normalize();
        for(int i=0;i<sides;i++) {
            double a=i*Math.PI*2/sides,bb=(i+1)*Math.PI*2/sides;
            Vector3f a0=point(from,u,v,radius,a),a1=point(from,u,v,radius,bb);
            Vector3f b0=point(to,u,v,radius,a),b1=point(to,u,v,radius,bb);
            vertex(out,m,a0.x,a0.y,a0.z,r,g,b,alpha);vertex(out,m,b0.x,b0.y,b0.z,r,g,b,alpha);
            vertex(out,m,b1.x,b1.y,b1.z,r,g,b,alpha);vertex(out,m,a1.x,a1.y,a1.z,r,g,b,alpha);
        }
    }

    private static Vector3f point(Vector3f center,Vector3f u,Vector3f v,float radius,double angle) {
        return new Vector3f(center).fma((float)Math.cos(angle)*radius,u).fma((float)Math.sin(angle)*radius,v);
    }
    private static void vertex(VertexConsumer out,Matrix4f m,float x,float y,float z,
                               float r,float g,float b,float a) {
        out.addVertex(m,x,y,z).setColor(r,g,b,a);
    }
}
