package com.kodu16.vsie.content.vectorthruster.client;

import com.kodu16.vsie.content.vectorthruster.AbstractVectorThrusterBlockEntity;
import com.kodu16.vsie.vsie;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;


@SuppressWarnings({"removal"})
public class AbstractVectorThrusterModel extends DefaultedBlockGeoModel<AbstractVectorThrusterBlockEntity> {

    public AbstractVectorThrusterModel() {
        super(ResourceLocation.fromNamespaceAndPath(vsie.ID, "vector_thruster"));
    }

    @Override
    public ResourceLocation getModelResource(AbstractVectorThrusterBlockEntity thruster) {
        return switch (thruster.getthrustertype()) {
            case "basic_vector" -> ResourceLocation.fromNamespaceAndPath(vsie.ID, "geo/block/basic_vector_thruster.geo.json");
            default -> throw new IllegalStateException("Unexpected value: " + thruster.getthrustertype());
        };
    }

    @Override
    public ResourceLocation getTextureResource(AbstractVectorThrusterBlockEntity thruster) {
        return switch (thruster.getthrustertype()) {
            case "basic_vector" -> ResourceLocation.fromNamespaceAndPath(vsie.ID, "textures/block/basic_vector_thruster.png");
            default -> throw new IllegalStateException("Unexpected value: " + thruster.getthrustertype());
        };
    }

    @Override
    public ResourceLocation getAnimationResource(AbstractVectorThrusterBlockEntity thruster) {
        return switch (thruster.getthrustertype()) {
            case "basic_vector" -> ResourceLocation.fromNamespaceAndPath(vsie.ID, "animations/block/basic_vector_thruster_anim.json");
            default -> throw new IllegalStateException("Unexpected value: " + thruster.getthrustertype());
        };
    }

    @Override
    public void setCustomAnimations(AbstractVectorThrusterBlockEntity animatable, long instanceId, AnimationState<AbstractVectorThrusterBlockEntity> animationState) {
        GeoBone spinner = getAnimationProcessor().getBone("spinner");
        GeoBone nozzle = getAnimationProcessor().getBone("nozzle");
        if (spinner == null || nozzle == null) {
            return;
        }

        // One direction-based quaternion pose feeds both the two mechanical bones and the trailing flame.
        var pose = animatable.getRenderedNozzleAngles(animationState.getPartialTick());

        // Set every involved axis explicitly: shared baked bones must not retain another instance's pose.
        spinner.setRotX(0);
        spinner.setRotY((float) Math.PI);
        // Let It Walk's yaw maps to model Z; the neutral Y half-turn reverses the child's pitch axis.
        spinner.setRotZ((float)pose.roll());
        nozzle.setRotX((float)(Math.PI-pose.pitch()));
        nozzle.setRotY(0);
        nozzle.setRotZ(0);
    }
}
