package com.kodu16.vsie.content.turret.heavyturret.heavyelectromagnetturret;

// NeoForge 1.21.1 迁移：ResourceLocation 构造器已不可用，这里统一改用静态工厂方法创建资源ID。

import com.kodu16.vsie.content.turret.AbstractTurretBlockEntity;
import com.kodu16.vsie.vsie;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;

@SuppressWarnings("removal")
public class HeavyElectroMagnetTurretModel extends DefaultedBlockGeoModel<HeavyElectroMagnetTurretBlockEntity> {
    public HeavyElectroMagnetTurretModel() {
        super(ResourceLocation.fromNamespaceAndPath(vsie.ID, "heavy_electromagnet_turret"));
    }
    @Override
    public ResourceLocation getModelResource(HeavyElectroMagnetTurretBlockEntity turret) {
        return ResourceLocation.fromNamespaceAndPath(vsie.ID, "geo/block/heavy_electromagnet_turret.geo.json");
    }
    public ResourceLocation getTextureResource(HeavyElectroMagnetTurretBlockEntity turret) {
        return ResourceLocation.fromNamespaceAndPath(vsie.ID, "textures/block/heavy_electromagnet_turret.png");
    }
    public ResourceLocation getAnimationResource(HeavyElectroMagnetTurretBlockEntity turret) {
        return ResourceLocation.fromNamespaceAndPath(vsie.ID, "animations/block/turret/heavy_electromagnet_turret_anim.json");
    }

    @Override
    public void setCustomAnimations(HeavyElectroMagnetTurretBlockEntity animatable, long instanceId, AnimationState<HeavyElectroMagnetTurretBlockEntity> animationState) {
        GeoBone turret = getAnimationProcessor().getBone("turret");
        GeoBone cannon = getAnimationProcessor().getBone("cannon");
        if(turret != null && cannon != null) {
            float xRot = lerp(animatable.prevxrot, getX(animatable));
            float yRot = lerp(animatable.prevyrot, getY(animatable));
            animatable.prevxrot = xRot;
            animatable.prevyrot = yRot;
            cannon.setRotZ(xRot);
            turret.setRotY((float) (yRot+Math.PI));
        }
    }
    private float lerp(float start, float end) {
        return Mth.rotLerp(0.1F, start * Mth.RAD_TO_DEG, end * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
    }

    private float getX(AbstractTurretBlockEntity animatable) {
        // Use the saved pose before GeckoLib receives its first ticket.
        Float x = animatable.getAnimData(AbstractTurretBlockEntity.XROT);
        if (x == null) return animatable.xRot0;
        if(x != null) {
            return x;
        }
        return 0;
    }

    private float getY(AbstractTurretBlockEntity animatable) {
        // Use the saved pose before GeckoLib receives its first ticket.
        Float y = animatable.getAnimData(AbstractTurretBlockEntity.YROT);
        if (y == null) return animatable.yRot0;
        if(y != null) {
            return y;
        }
        return 0;
    }
}
