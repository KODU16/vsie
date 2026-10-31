package com.kodu16.vsie.content.bullet.entity;

import com.kodu16.vsie.content.bullet.AbstractBulletEntity;
import com.kodu16.vsie.content.bullet.BulletData;
import com.lowdragmc.photon.client.fx.EntityEffectExecutor;
import com.kodu16.vsie.foundation.client.ProjectileEffectExecutor;
import com.kodu16.vsie.foundation.projectile.PenetrationBlockDamage;
import com.lowdragmc.photon.client.fx.FX;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

public class HeavyElectroMagnetBulletEntity extends AbstractBulletEntity {
    public static final double SPEED = 50.0D;
    private static final float BLOCK_BREAK_TNT_CHANCE = 0.0F;
    private static final int PIERCING_DURATION_TICKS = 10;
    private static final double BLOCK_BREAK_RADIUS = 5.0D;
    private int configuredMaxLifeTimeTicks = -1;
    private boolean lifetimeExpireExplosionEnabled = true;

    public HeavyElectroMagnetBulletEntity(EntityType<? extends AbstractBulletEntity> type, Level pLevel) {
        super(type, pLevel);
        // Function: reuse particle bullet behavior while binding the heavy electromagnetic trail FX.
        setDataBase(BulletData.createHeavyElectroMagnetBulletDefault());
    }

    @Override
    public double getSpeed() {
        // Function: heavy electromagnetic bullets currently use a constant tunable speed.
        return SPEED;
    }

    @Override
    public int startemitticks() {
        return 1;
    }

    @Override
    public int stopemitticks() {
        return getMaxLifeTime();
    }

    @Override
    protected float getBlockBreakTntChance() {
        return BLOCK_BREAK_TNT_CHANCE;
    }

    @Override
    protected double getBlockBreakRadius() {
        return BLOCK_BREAK_RADIUS;
    }

    protected int getPiercingDurationTicks() {
        return PIERCING_DURATION_TICKS;
    }

    public void configureMaxLifeTimeTicks(int maxLifeTimeTicks) {
        // Function: heavy-turret shots can override the shared bullet lifetime to prevent long-lived misses from piling up.
        this.configuredMaxLifeTimeTicks = maxLifeTimeTicks > 0 ? maxLifeTimeTicks : -1;
    }

    public void configureLifetimeExpireExplosion(boolean enabled) {
        // Function: timeout explosions are optional so cleanup can stay cheap when a weapon emits many rounds.
        this.lifetimeExpireExplosionEnabled = enabled;
    }

    @Override
    protected boolean shouldDiscardAfterEntityHit(EntityHitResult result) {
        // Preserve through-flight on entity contacts; only block contact consumes the one-shot terrain path.
        return false;
    }

    @Override
    protected boolean shouldDiscardAfterBlockHit(BlockHitResult result) {
        // Duration now measures one-shot penetration distance, never a surviving impact entity.
        return true;
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        Entity target = result.getEntity();
        if (target != null) {
            target.hurt(this.level().damageSources().onFire(), 15);
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        // End tracking/Photon emission at the actual contact before invoking any destructive callbacks.
        this.setPos(result.getLocation());
        this.discard();
        if (breaksBlocksEnabled() && this.level() instanceof ServerLevel serverLevel) {
            PenetrationBlockDamage.destroy(serverLevel,result.getLocation(),getDeltaMovement(),
                    getPiercingDurationTicks(),getBlockBreakRadius(),result.getBlockPos());
        }
    }

    @Override
    protected int getMaxLifeTime() {
        return configuredMaxLifeTimeTicks > 0 ? configuredMaxLifeTimeTicks : super.getMaxLifeTime();
    }

    @Override
    protected void explodeAndDiscardAfterLifetime() {
        if (!lifetimeExpireExplosionEnabled) {
            this.discard();
            return;
        }
        super.explodeAndDiscardAfterLifetime();
    }

    @Override
    public java.util.List<com.kodu16.vsie.foundation.projectile.ProjectileFxSpec> photonEffects() {
        // Match the native lifecycle's +Y-to-velocity orientation in the independent visual stream.
        return super.photonEffects().stream().map(spec -> new com.kodu16.vsie.foundation.projectile.ProjectileFxSpec(
                spec.id(), spec.scale(), spec.rotX(), spec.rotY(), spec.rotZ(), true)).toList();
    }

    @Override
    protected void startLifecycleFx(FX fx) {
        var effect = new ProjectileEffectExecutor(fx, this.level(), this, EntityEffectExecutor.AutoRotate.NONE);
        Vec3 velocity = this.getDeltaMovement();
        if (velocity.lengthSqr() > 1.0E-6D) {
            Vec3 direction = velocity.normalize();
            // Function: heavy electromagnetic FX uses local +Y as its forward axis, so align +Y to bullet velocity.
            effect.setRotation(new Quaternionf().rotationTo(
                    0.0F, 1.0F, 0.0F,
                    (float) direction.x,
                    (float) direction.y,
                    (float) direction.z
            ));
        }
        effect.setForcedDeath(false);
        effect.start();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("ConfiguredMaxLifeTimeTicks", this.configuredMaxLifeTimeTicks);
        tag.putBoolean("LifetimeExpireExplosionEnabled", this.lifetimeExpireExplosionEnabled);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("ConfiguredMaxLifeTimeTicks")) {
            this.configuredMaxLifeTimeTicks = tag.getInt("ConfiguredMaxLifeTimeTicks");
        }
        if (tag.contains("LifetimeExpireExplosionEnabled")) {
            this.lifetimeExpireExplosionEnabled = tag.getBoolean("LifetimeExpireExplosionEnabled");
        }
        // Legacy post-impact counters are intentionally ignored; they no longer control flight.
    }
}
