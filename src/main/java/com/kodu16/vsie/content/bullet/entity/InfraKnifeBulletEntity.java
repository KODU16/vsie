package com.kodu16.vsie.content.bullet.entity;

import com.kodu16.vsie.content.bullet.AbstractBulletEntity;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.foundation.projectile.CompactImpactShape;
import com.kodu16.vsie.foundation.projectile.DroplessImpactScope;
import com.kodu16.vsie.network.fx.FxPositionS2CPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public class InfraKnifeBulletEntity extends AbstractBulletEntity {
    public static final double SPEED = 30.0D;
    private static final ResourceLocation HIT_FX = ResourceLocation.fromNamespaceAndPath("vsie", "cenix_plasma_bullet_hit");
    private static final int RENDER_COLOR = 0xC0B33333;
    private static final float RENDER_LENGTH = 9F;
    private static final float RENDER_WIDTH = 0.3F;

    public InfraKnifeBulletEntity(EntityType<? extends AbstractBulletEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public double getSpeed() {
        // Function: infra-knife bullets fly twice as fast as the base particle bullet.
        return SPEED;
    }

    @Override
    public int startemitticks() {
        return Integer.MAX_VALUE;
    }

    @Override
    public int stopemitticks() {
        return 0;
    }

    @Override
    public int getRenderColor() {
        return RENDER_COLOR;
    }

    @Override
    public float getRenderLength() {
        return RENDER_LENGTH;
    }

    @Override
    public float getRenderWidth() {
        return RENDER_WIDTH;
    }

    @Override
    public int getRenderStartTick() {
        return 0;
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (level() instanceof ServerLevel serverLevel) {
            // One visual-only Photon instance; no TNT rays, explosion events, fire or area entity damage.
            var point = result.getLocation();
            var effect = new FxPositionS2CPacket(HIT_FX, point.x, point.y, point.z,
                    new Quaternionf(), new Vector3f(0.5F), false, true);
            for (var player : serverLevel.players()) PacketDistributor.sendToPlayer(player, effect);
            destroyCompactArea(serverLevel, result.getBlockPos());
        }
        discard();
    }

    private void destroyCompactArea(ServerLevel level, BlockPos center) {
        try (var ignored = DroplessImpactScope.enter()) {
            for (var offset : CompactImpactShape.OFFSETS) {
                BlockPos pos = center.offset(offset.x(), offset.y(), offset.z());
                if (!loadedImpactNeighborhood(level, pos)) continue;
                var state = level.getBlockState(pos);
                if (!canBulletBreakBlock(level, pos, state)) continue;
                // Keep block-entity/ship/cache removal callbacks, but skip loot and per-block break-particle events.
                level.setBlock(pos, state.getFluidState().createLegacyBlock(), 3);
            }
        }
    }

    private static boolean loadedImpactNeighborhood(ServerLevel level, BlockPos pos) {
        if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) return false;
        // Sable plot access is non-loading even for empty plot holders; do not require galaxy world chunks.
        if (ServerShipUtils.getSubLevelAtBlockPos(level, pos) != null) return true;
        // Sable updates the six neighbors and their neighbors; avoid synchronous reads across terrain chunk edges.
        for (int x = (pos.getX() - 2) >> 4; x <= (pos.getX() + 2) >> 4; x++)
            for (int z = (pos.getZ() - 2) >> 4; z <= (pos.getZ() + 2) >> 4; z++)
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
    }
}
