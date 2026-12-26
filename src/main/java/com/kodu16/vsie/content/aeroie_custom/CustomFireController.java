package com.kodu16.vsie.content.aeroie_custom;

import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

// Resolve on receipt because GeckoLib can construct the controller before the definition arrives.
final class CustomFireController<T extends GeoBlockEntity & CustomDeviceBlockEntity> extends AnimationController<T> {
    private final T device;
    CustomFireController(T device) {
        super(device, "custom_fire", 0, state -> PlayState.STOP);
        this.device = device;
    }

    @Override public boolean tryTriggerAnimation(String name) {
        var d = device.getDefinition();
        if (!"shoot".equals(name) || d.fireAnimation.isBlank()) return false;
        String clip = d.fireAnimationName.isBlank()
                ? CustomTurretAnimationResources.defaultAnimationName(d.deviceType,d.fireAnimation) : d.fireAnimationName;
        if (clip == null || clip.isBlank()) return false;
        // Interrupt even an unfinished clip so rapid volleys restart at the first keyframe.
        stop();
        forceAnimationReset();
        triggerableAnim("shoot", RawAnimation.begin().then(clip, Animation.LoopType.PLAY_ONCE));
        return super.tryTriggerAnimation(name);
    }
}
