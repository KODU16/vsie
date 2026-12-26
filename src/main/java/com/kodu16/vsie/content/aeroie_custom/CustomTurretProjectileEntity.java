package com.kodu16.vsie.content.aeroie_custom;

import com.kodu16.vsie.config.CombatDamage;

import com.kodu16.vsie.content.bullet.AbstractBulletEntity;
import com.kodu16.vsie.content.bullet.BulletData;
import com.lowdragmc.photon.client.fx.EntityEffectExecutor;
import com.kodu16.vsie.foundation.client.ProjectileEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Definition-configured projectile emitted by non-energy custom turrets. */
public final class CustomTurretProjectileEntity extends AbstractBulletEntity {
    private static final net.minecraft.network.syncher.EntityDataAccessor<Float> DATA_SPEED =
            SynchedEntityData.defineId(CustomTurretProjectileEntity.class, net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Float> DATA_SCALE =
            SynchedEntityData.defineId(CustomTurretProjectileEntity.class, net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> DATA_LIFETIME =
            SynchedEntityData.defineId(CustomTurretProjectileEntity.class, net.minecraft.network.syncher.EntityDataSerializers.INT);
    private static final net.minecraft.network.syncher.EntityDataAccessor<String> DATA_PROJECTILE_FX =
            SynchedEntityData.defineId(CustomTurretProjectileEntity.class, net.minecraft.network.syncher.EntityDataSerializers.STRING);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Float> DATA_PROJECTILE_FX_SCALE =
            SynchedEntityData.defineId(CustomTurretProjectileEntity.class, net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Float> DATA_PROJECTILE_FX_ROT_X =
            SynchedEntityData.defineId(CustomTurretProjectileEntity.class, net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Float> DATA_PROJECTILE_FX_ROT_Y =
            SynchedEntityData.defineId(CustomTurretProjectileEntity.class, net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Float> DATA_PROJECTILE_FX_ROT_Z =
            SynchedEntityData.defineId(CustomTurretProjectileEntity.class, net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
    private static final net.minecraft.network.syncher.EntityDataAccessor<CompoundTag> DATA_MODEL =
            SynchedEntityData.defineId(CustomTurretProjectileEntity.class, net.minecraft.network.syncher.EntityDataSerializers.COMPOUND_TAG);
    // Identical rounds share one validated visual snapshot; bound the client-side configuration cache.
    private static final java.util.Map<CompoundTag, CustomProjectileModel> CLIENT_MODELS =
            new java.util.LinkedHashMap<>(32, 0.75F, true) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<CompoundTag, CustomProjectileModel> entry) { return size() > 128; }
            };
    private CompoundTag configuredModel = new CompoundTag();
    private CompoundTag clientModelTag;
    private CustomProjectileModel clientModel;
    private net.minecraft.core.BlockPos modelSourcePos = net.minecraft.core.BlockPos.ZERO;

    private double configuredSpeed = com.kodu16.vsie.foundation.projectile.ProjectileBallistics.BULLET_SPEED;
    private float configuredScale = 1.0F;
    private float configuredDamage = 15.0F;
    private String damageId = "";
    private boolean fromWeapon;
    private CombatDamage profile() { return CombatDamage.custom(fromWeapon,damageId,"projectile"); }
    private float configuredExplosionRadius;
    // Persist the original seconds so impacts use a one-shot, whole-block distance.
    private double configuredPenetrationSeconds;
    private int configuredLifetimeTicks = com.kodu16.vsie.foundation.projectile.ProjectileBallistics.BULLET_LIFETIME;
    private String configuredProjectileFx = "";
    private float configuredProjectileFxScale = 1.0F;
    private final float[] configuredProjectileFxRotation = new float[]{0.0F, 0.0F, 0.0F};
    private String clientAppliedProjectileFx = "";

    public CustomTurretProjectileEntity(EntityType<? extends AbstractBulletEntity> type, Level level) {
        super(type, level);
    }

    // Keep the existing configuration entry point available to integrations.
    public void configure(CustomDeviceDefinition definition) { configure(definition, blockPosition()); }

    public void configure(CustomDeviceDefinition definition, net.minecraft.core.BlockPos sourcePos) {
        modelSourcePos = sourcePos.immutable();
        double strength=1.0D;
        if (level() instanceof net.minecraft.server.level.ServerLevel server
                && server.getBlockEntity(sourcePos) instanceof com.kodu16.vsie.content.weapon.AbstractWeaponBlockEntity weapon
                && !weapon.isEnergyWeapon()) {
            var owner=weapon.automaticOwner();
            if (owner != null) strength=owner.weaponStrength();
        } else if (level().getBlockEntity(sourcePos) instanceof CustomTurretBlockEntity turret
                && !turret.isEnergyTurret()) {
            var owner=com.kodu16.vsie.content.controlseat.automatic.AutomaticControlSeatBlockEntity.owner(
                    turret,turret.getLinkedControlSeatPos(),3);
            if (owner != null) strength=owner.weaponStrength();
        }
        configuredModel = definition.projectileModel.enabled() ? definition.projectileModel.toTag() : new CompoundTag();
        entityData.set(DATA_MODEL, configuredModel);
        // Function: definitions store blocks/second while entities advance in blocks/tick.
        configuredSpeed = definition.projectileSpeedBlocksPerSecond / 20.0D;
        configuredScale = definition.projectileScale;
        // Persist the launcher identity when a managed flight loses its source block.
        fromWeapon = "weapon".equals(definition.deviceType);
        damageId = definition.id;
        configuredDamage = definition.projectileDamage;
        configuredExplosionRadius = (float)(definition.projectileExplosionRadius*strength);
        configuredPenetrationSeconds = definition.projectilePenetrationSeconds*strength;
        configuredLifetimeTicks = Math.max(1,(int)Math.ceil(definition.projectileLifetimeTicks*strength));
        configuredProjectileFx = definition.projectileFx.fx;
        configuredProjectileFxScale = definition.projectileFx.scale;
        System.arraycopy(definition.projectileFx.rotation, 0, configuredProjectileFxRotation, 0,
                Math.min(definition.projectileFx.rotation.length, configuredProjectileFxRotation.length));
        entityData.set(DATA_SPEED, (float) configuredSpeed);
        entityData.set(DATA_SCALE, configuredScale);
        entityData.set(DATA_LIFETIME, configuredLifetimeTicks);
        entityData.set(DATA_PROJECTILE_FX, configuredProjectileFx);
        syncProjectileFxData();
    }

    @Override
    public void tick() {
        if (level().isClientSide()) {
            applySyncedProjectileFx();
        }
        super.tick();
    }

    private void applySyncedProjectileFx() {
        String fx = entityData.get(DATA_PROJECTILE_FX);
        if (fx == null || fx.isBlank() || fx.equals(clientAppliedProjectileFx)) {
            return;
        }
        // Function: custom projectile FX starts from the entity after its spawn data exists on the client.
        setDataBase(BulletData.createWithAwake(CustomFxResources.toResourceLocation(fx)));
        clientAppliedProjectileFx = fx;
    }

    // Decode only on the client when the visual configuration changes, never per server impact callback.
    public CustomProjectileModel projectileModel() {
        CompoundTag current = entityData.get(DATA_MODEL);
        if (clientModel == null || clientModelTag != current) {
            clientModelTag = current;
            clientModel = CLIENT_MODELS.computeIfAbsent(current, CustomProjectileModel::fromTag);
        }
        return clientModel;
    }

    public float projectileModelScale() { return entityData.get(DATA_SCALE); }
    public net.minecraft.core.BlockPos modelSourcePos() { return modelSourcePos; }

    @Override
    public double getSpeed() {
        return entityData.get(DATA_SPEED);
    }

    @Override
    protected int getMaxLifeTime() {
        return entityData.get(DATA_LIFETIME);
    }

    @Override
    public int startemitticks() {
        return 1;
    }

    @Override
    public int stopemitticks() {
        return entityData.get(DATA_LIFETIME);
    }

    @Override
    public float getRenderLength() {
        return 4.0F * entityData.get(DATA_SCALE);
    }

    @Override
    public float getRenderWidth() {
        return entityData.get(DATA_SCALE);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        Entity target = result.getEntity();
        profile().hit(target,level().damageSources().generic(),configuredDamage);
        penetrate(result.getLocation(), null);
        explode(result.getLocation());
        discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        penetrate(result.getLocation(), result.getBlockPos());
        explode(result.getLocation());
        discard();
    }

    private void penetrate(net.minecraft.world.phys.Vec3 contact, net.minecraft.core.BlockPos directHit) {
        // Settle the complete terrain path at contact; the projectile never survives for this duration.
        var profile = profile();
        if (!breaksBlocksEnabled() || !profile.blocks() || !(level() instanceof ServerLevel server)) return;
        double distance = Math.floor(configuredSpeed * 20.0D * configuredPenetrationSeconds * profile.depth());
        if (distance >= 1 && getDeltaMovement().lengthSqr() > 1E-12)
            com.kodu16.vsie.foundation.projectile.PenetrationBlockDamage.destroy(server,contact,
                    getDeltaMovement().normalize().scale(distance),1,profile.size(0),directHit);
        else if (profile.radius() > 0 && directHit != null)
            profile.area(server,directHit,0,p -> breakBlockAsMined(server,p));
    }

    private void explode(net.minecraft.world.phys.Vec3 position) {
        profile().blast(level(),this,position,configuredExplosionRadius);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        // Function: client motion and rendering read the definition-authored speed, scale and lifetime at spawn.
        builder.define(DATA_MODEL, new CompoundTag());
        builder.define(DATA_SPEED, (float) com.kodu16.vsie.foundation.projectile.ProjectileBallistics.BULLET_SPEED);
        builder.define(DATA_SCALE, 1.0F);
        builder.define(DATA_LIFETIME, com.kodu16.vsie.foundation.projectile.ProjectileBallistics.BULLET_LIFETIME);
        builder.define(DATA_PROJECTILE_FX, "");
        builder.define(DATA_PROJECTILE_FX_SCALE, 1.0F);
        builder.define(DATA_PROJECTILE_FX_ROT_X, 0.0F);
        builder.define(DATA_PROJECTILE_FX_ROT_Y, 0.0F);
        builder.define(DATA_PROJECTILE_FX_ROT_Z, 0.0F);
    }

    @Override
    protected void startLifecycleFx(FX fx) {
        var effect = new ProjectileEffectExecutor(fx, this.level(), this, EntityEffectExecutor.AutoRotate.XROT);
        float scale = entityData.get(DATA_PROJECTILE_FX_SCALE);
        // Function: projectile-bound custom FX follows the entity and uses definition-authored transform offsets.
        effect.setScale(new Vector3f(scale, scale, scale));
        effect.setRotation(new Quaternionf()
                .rotateX((float) Math.toRadians(entityData.get(DATA_PROJECTILE_FX_ROT_X)))
                .rotateY((float) Math.toRadians(entityData.get(DATA_PROJECTILE_FX_ROT_Y)))
                .rotateZ((float) Math.toRadians(entityData.get(DATA_PROJECTILE_FX_ROT_Z))));
        effect.setForcedDeath(false);
        effect.start();
    }

    @Override
    public java.util.List<com.kodu16.vsie.foundation.projectile.ProjectileFxSpec> photonEffects() {
        // Custom FX transforms must survive loss of native entity tracking, not just its resource name.
        String id = entityData.get(DATA_PROJECTILE_FX);
        if (id == null || id.isBlank()) return super.photonEffects();
        return java.util.List.of(new com.kodu16.vsie.foundation.projectile.ProjectileFxSpec(
                CustomFxResources.toResourceLocation(id), entityData.get(DATA_PROJECTILE_FX_SCALE),
                entityData.get(DATA_PROJECTILE_FX_ROT_X), entityData.get(DATA_PROJECTILE_FX_ROT_Y), entityData.get(DATA_PROJECTILE_FX_ROT_Z)));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("CustomProjectileModel", configuredModel);
        tag.putLong("CustomModelSourcePos", modelSourcePos.asLong());
        tag.putDouble("CustomSpeed", configuredSpeed);
        tag.putFloat("CustomScale", configuredScale);
        tag.putString("DamageId",damageId);
        tag.putBoolean("DamageWeapon",fromWeapon);
        tag.putFloat("CustomDamage", configuredDamage);
        tag.putFloat("CustomExplosionRadius", configuredExplosionRadius);
        tag.putDouble("CustomPenetrationSeconds", configuredPenetrationSeconds);
        tag.putInt("CustomLifetime", configuredLifetimeTicks);
        tag.putString("CustomProjectileFx", configuredProjectileFx);
        tag.putFloat("CustomProjectileFxScale", configuredProjectileFxScale);
        tag.putFloat("CustomProjectileFxRotX", configuredProjectileFxRotation[0]);
        tag.putFloat("CustomProjectileFxRotY", configuredProjectileFxRotation[1]);
        tag.putFloat("CustomProjectileFxRotZ", configuredProjectileFxRotation[2]);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        configuredModel = tag.getCompound("CustomProjectileModel");
        modelSourcePos = net.minecraft.core.BlockPos.of(tag.getLong("CustomModelSourcePos"));
        entityData.set(DATA_MODEL, configuredModel);
        if (tag.contains("CustomSpeed")) configuredSpeed = tag.getDouble("CustomSpeed");
        if (tag.contains("CustomScale")) configuredScale = tag.getFloat("CustomScale");
        damageId = tag.getString("DamageId");
        fromWeapon = tag.getBoolean("DamageWeapon");
        if (tag.contains("CustomDamage")) configuredDamage = tag.getFloat("CustomDamage");
        if (tag.contains("CustomExplosionRadius")) configuredExplosionRadius = tag.getFloat("CustomExplosionRadius");
        configuredPenetrationSeconds = tag.getDouble("CustomPenetrationSeconds");
        if (tag.contains("CustomLifetime")) configuredLifetimeTicks = tag.getInt("CustomLifetime");
        if (tag.contains("CustomProjectileFx")) {
            configuredProjectileFx = tag.getString("CustomProjectileFx");
        }
        if (tag.contains("CustomProjectileFxScale")) configuredProjectileFxScale = tag.getFloat("CustomProjectileFxScale");
        if (tag.contains("CustomProjectileFxRotX")) configuredProjectileFxRotation[0] = tag.getFloat("CustomProjectileFxRotX");
        if (tag.contains("CustomProjectileFxRotY")) configuredProjectileFxRotation[1] = tag.getFloat("CustomProjectileFxRotY");
        if (tag.contains("CustomProjectileFxRotZ")) configuredProjectileFxRotation[2] = tag.getFloat("CustomProjectileFxRotZ");
        entityData.set(DATA_SPEED, (float) configuredSpeed);
        entityData.set(DATA_SCALE, configuredScale);
        entityData.set(DATA_LIFETIME, configuredLifetimeTicks);
        entityData.set(DATA_PROJECTILE_FX, configuredProjectileFx);
        syncProjectileFxData();
    }

    private void syncProjectileFxData() {
        // Function: synced FX transform lets late-spawned or NBT-restored projectiles render consistently on clients.
        entityData.set(DATA_PROJECTILE_FX_SCALE, configuredProjectileFxScale);
        entityData.set(DATA_PROJECTILE_FX_ROT_X, configuredProjectileFxRotation[0]);
        entityData.set(DATA_PROJECTILE_FX_ROT_Y, configuredProjectileFxRotation[1]);
        entityData.set(DATA_PROJECTILE_FX_ROT_Z, configuredProjectileFxRotation[2]);
    }
}
