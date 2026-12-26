package com.kodu16.vsie.utility;

import com.kodu16.vsie.network.fx.FxBlockS2CPacket;
import com.kodu16.vsie.content.misc.enemy_cannon.EnemyCannonTracerEffects;
import com.kodu16.vsie.content.misc.enemy_cannon.client.EnemyCannonTrailExecutor;
import com.kodu16.vsie.network.fx.FxEntityS2CPacket;
import com.kodu16.vsie.network.fx.FxPositionS2CPacket;
import com.kodu16.vsie.content.aeroie_custom.CustomFxResources;
import com.kodu16.vsie.foundation.client.AeroIEEffectVisibility;
import com.kodu16.vsie.foundation.client.ProjectileEffectExecutor;
import com.kodu16.vsie.foundation.client.WorldPositionEffectExecutor;
import com.kodu16.vsie.foundation.client.WorldBlockEffectExecutor;
import net.minecraft.world.phys.Vec3;
import com.lowdragmc.photon.client.fx.EntityEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.Optional;
import java.util.function.Function;

public final class vsieFxHelper {
    // Missing external effects are reported once, rather than silently failing on every projectile frame.
    private static final java.util.Set<ResourceLocation> FAILED_CUSTOM_FX = java.util.concurrent.ConcurrentHashMap.newKeySet();
    // Extracts FX units while supporting both flat data and nested "fx" data.
    public static Optional<FxData.FxUnit> extractFxUnit(@Nullable FxData fxData, Function<FxData, FxData.FxUnit> mapper) {
        return Optional.ofNullable(fxData).map(data -> data.resolveUnit(mapper));
    }

    @OnlyIn(Dist.CLIENT)
    public static @Nullable FX resolveFx(ResourceLocation location) {
        FX fx = FXHelper.getFX(location);
        if (fx != null || !CustomFxResources.NAMESPACE.equals(location.getNamespace())) {
            return fx;
        }
        try (var stream = CustomFxResources.open(location)) {
            FX customFx = new FX();
            customFx.setFxLocation(location);
            customFx.deserializeNBT(com.lowdragmc.lowdraglib2.Platform.getFrozenRegistry(),
                    NbtIo.readCompressed(stream, NbtAccounter.unlimitedHeap()));
            return customFx;
        } catch (Exception externalFailure) {
            // Bundled examples remain usable even when an old placed snapshot references a missing external copy.
            String path = location.getPath().equals("aeroie_projectile_trail") ? "custom_double_frost_wake" : location.getPath();
            var bundled = ResourceLocation.fromNamespaceAndPath("vsie", "fx/" + path + ".fx");
            var resource = Minecraft.getInstance().getResourceManager().getResource(bundled);
            if (resource.isPresent()) try (var stream = resource.get().open()) {
                FX fallback = new FX(); fallback.setFxLocation(location);
                fallback.deserializeNBT(com.lowdragmc.lowdraglib2.Platform.getFrozenRegistry(),
                        NbtIo.readCompressed(stream, NbtAccounter.unlimitedHeap()));
                return fallback;
            } catch (Exception bundledFailure) { externalFailure.addSuppressed(bundledFailure); }
            if (FAILED_CUSTOM_FX.add(location)) com.mojang.logging.LogUtils.getLogger().warn(
                    "[AeroIE] Cannot load custom projectile/muzzle FX {}", location, externalFailure);
            return null;
        }
    }

    @OnlyIn(Dist.CLIENT)
    public static void clientTriggerEntityFx(FxEntityS2CPacket triggerPacket) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            Entity entity = level.getEntity(triggerPacket.getEntityID());
            if (entity != null) {
                if (triggerPacket.isStop()) {
                    stopEntityFx(entity, triggerPacket.getFx());
                    return;
                }
                FX fx = resolveFx(triggerPacket.getFx());
                if (fx != null) {
                    // All AeroIE-triggered FX remain visible, including externally supplied custom resources.
                    // Tune enemy trail lifetime per shell without mutating the shared Photon asset.
                    var effect = AeroIEEffectVisibility.mark(EnemyCannonTracerEffects.TRAIL.equals(triggerPacket.getFx())
                            ? new EnemyCannonTrailExecutor(fx, level, entity)
                            : new ProjectileEffectExecutor(fx, level, entity, EntityEffectExecutor.AutoRotate.NONE));
                    // Function: entity FX can be attached away from the entity origin for large ship-scale effects.
                    effect.setOffset(triggerPacket.getOffset());
                    effect.setScale(triggerPacket.getScale());
                    effect.setForcedDeath(triggerPacket.isForceDead());
                    effect.start();
                }
            }
        }
    }

    // Function: terminate only matching FX instances attached to this entity.
    private static void stopEntityFx(Entity entity, net.minecraft.resources.ResourceLocation fxLocation) {
        var effects = EntityEffectExecutor.CACHE.get(entity);
        if (effects == null) {
            return;
        }
        effects.removeIf(effect -> {
            if (!fxLocation.equals(effect.getFx().getFxLocation())) {
                return false;
            }
            if (effect.getRuntime() != null) {
                effect.getRuntime().destroy(true);
            }
            return true;
        });
        if (effects.isEmpty()) {
            EntityEffectExecutor.CACHE.remove(entity);
        }
    }

    @OnlyIn(Dist.CLIENT)
    public static void clientTriggerBlockEffectFx(FxBlockS2CPacket triggerPacket) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            BlockPos pos = triggerPacket.getBlockPos();
            FX fx = resolveFx(triggerPacket.getFx());
            if (fx != null) {
                // DeepSpace does not keep ordinary air chunks loaded; only a confirmed owner change ends this FX.
                var effect = AeroIEEffectVisibility.mark(new WorldBlockEffectExecutor(fx, level, pos));
                effect.setForcedDeath(triggerPacket.isForceDead());
                effect.start();
            }
        }
    }

    @OnlyIn(Dist.CLIENT)
    public static void clientTriggerPositionEffectFx(FxPositionS2CPacket triggerPacket) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            com.kodu16.vsie.content.misc.spawn.SpawnArrivalClientEffects.accept(level,triggerPacket);
            // Shield ripples use batched texture quads; do not also create the old Photon particles.
            if (com.kodu16.vsie.content.shield.client.ShieldHitEffects.ID.equals(triggerPacket.getFx())) {
                com.kodu16.vsie.content.shield.client.ShieldHitEffects.play(level, triggerPacket);
                return;
            }
            FX fx = resolveFx(triggerPacket.getFx());
            if (fx != null) {
                // A position FX is independent of both terrain chunk residency and block state.
                var effect = AeroIEEffectVisibility.mark(new WorldPositionEffectExecutor(fx,level,
                        new Vec3(triggerPacket.getX(),triggerPacket.getY(),triggerPacket.getZ()),
                        new Vec3(triggerPacket.getVelocityX(),triggerPacket.getVelocityY(),triggerPacket.getVelocityZ())));
                // The opening shell and all child emitters share the same ship pose.
                effect.follow(triggerPacket.anchor());
                effect.setRotation(new Quaternionf(triggerPacket.getRotation()));
                effect.setScale(triggerPacket.getScale());
                effect.setForcedDeath(triggerPacket.isForceDead());
                // Function: Photon normally gates duplicate block FX; selected effects can opt into overlap.
                effect.setAllowMulti(triggerPacket.isAllowMulti());
                effect.start();
            }
        }
    }

}
