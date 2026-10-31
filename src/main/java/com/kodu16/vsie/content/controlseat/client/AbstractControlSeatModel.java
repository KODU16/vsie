package com.kodu16.vsie.content.controlseat.client;

import com.kodu16.vsie.content.controlseat.block.ControlSeatBlockEntity;
import com.kodu16.vsie.content.controlseat.vehicle.VehicleControlSeatBlockEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.animation.AnimationState;
import com.kodu16.vsie.vsie;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;

@SuppressWarnings({"removal"})
public class AbstractControlSeatModel extends DefaultedBlockGeoModel<ControlSeatBlockEntity> {
    // 当前使用灰白浅蓝配色，其余控制椅配色保留在同目录供后续切换。
    private static final ResourceLocation ACTIVE_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            vsie.ID, "textures/block/control_seat/gray_white_light_blue.png");

    // Reuse scratch rotation objects across instances; rendering never allocates per-frame poses.
    private final Quaternionf wheelRotation = new Quaternionf();
    private final Vector3f wheelEuler = new Vector3f();

    public AbstractControlSeatModel() {
        super(ResourceLocation.fromNamespaceAndPath(vsie.ID, "control_seat"));
    }

    @Override
    public ResourceLocation getModelResource(ControlSeatBlockEntity blockEntity) {
        // Both variants retain the authored seat body; the vehicle model adds its steering column.
        return ResourceLocation.fromNamespaceAndPath(vsie.ID, blockEntity.allowsDirectBodyControl()
                ? "geo/block/control_seat.geo.json" : "geo/block/vehicle_control_seat.geo.json");
    }

    @Override
    public ResourceLocation getTextureResource(ControlSeatBlockEntity blockEntity) {
        return blockEntity.allowsDirectBodyControl() ? ACTIVE_TEXTURE : ResourceLocation.fromNamespaceAndPath(
                vsie.ID, "textures/block/control_seat/vehicle_gray_white_light_blue.png");
    }

    @Override
    public ResourceLocation getAnimationResource(ControlSeatBlockEntity blockEntity) {
        return ResourceLocation.fromNamespaceAndPath(vsie.ID, "animations/block/control_seat_anim.json");
    }

    @Override
    public void setCustomAnimations(ControlSeatBlockEntity seat, long instanceId,
                                    AnimationState<ControlSeatBlockEntity> state) {
        if (!(seat instanceof VehicleControlSeatBlockEntity vehicle)) return;
        var wheel = getAnimationProcessor().getBone("vehicle_steering_wheel");
        if (wheel == null) return;
        var neutral = wheel.getInitialSnapshot();
        // Compose neutral tilt with local axle rotation, then respect GeckoLib's Z/Y/X bone order.
        // Only the explicit wheel bone moves: the column, mount and original seat stay stationary.
        wheelRotation.rotationZYX(neutral.getRotZ(), neutral.getRotY(), neutral.getRotX())
                .rotateZ(vehicle.getRenderedWheelRadians(state.getPartialTick()))
                .getEulerAnglesZYX(wheelEuler);
        wheel.updateRotation(wheelEuler.x, wheelEuler.y, wheelEuler.z);
    }

}
