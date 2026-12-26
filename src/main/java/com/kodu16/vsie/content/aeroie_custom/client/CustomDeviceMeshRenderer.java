package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomDeviceDefinition;
import com.kodu16.vsie.content.aeroie_custom.CustomDevicePointTransform;
import com.kodu16.vsie.content.aeroie_custom.CustomTurretBlockEntity;
import com.kodu16.vsie.content.aeroie_custom.CustomTurretRuntimePose;
import com.kodu16.vsie.content.aeroie_custom.CustomThrusterBlockEntity;
import com.kodu16.vsie.content.aeroie_custom.CustomWeaponBlockEntity;
import com.kodu16.vsie.network.turret.TurretFirePointC2SPacket;
import com.kodu16.vsie.registries.ModNetworking;
import com.mojang.blaze3d.vertex.PoseStack;
import com.kodu16.vsie.content.turret.TurretPointCoordinates;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector4f;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Applies definition parent transforms before emitting each external OBJ mesh. */
public final class CustomDeviceMeshRenderer {
    public static final ResourceLocation FALLBACK_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/block/stone.png");
    private static final Map<String, Long> LAST_FIREPOINT_SYNC = new HashMap<>();

    private CustomDeviceMeshRenderer() {
    }

    /** Uses GeckoLib's live bone matrices but preserves the existing gameplay point/effect machinery. */
    public static void renderGeckoPoint(com.kodu16.vsie.content.aeroie_custom.CustomDeviceBlockEntity device,
            String id, PoseStack renderPose, PoseStack samplePose, MultiBufferSource buffers) {
        // The local scene contains read-only neighbor copies, not live device gameplay effects.
        if (com.kodu16.vsie.content.worldobj.WorldObjPreviewScope.active()) return;
        CustomDeviceDefinition definition = device.getDefinition();
        if (device instanceof CustomTurretBlockEntity turret && CustomDeviceDefinition.isFirepointBoneGroup(id)) {
            int index = Integer.parseInt(id.substring(9));
            sampleFirepoint(turret, index, samplePose);
            if (turret.isEnergyTurret()) CustomTurretBeamRenderer.render(renderPose, buffers,
                    turret.getLaserDistance(index), definition.laserRadius, definition.laserColor);
        } else if (device instanceof CustomWeaponBlockEntity weapon && CustomDeviceDefinition.isFirepointBoneGroup(id)) {
            int index = Integer.parseInt(id.substring(9));
            sampleFirepoint(weapon, index, samplePose);
            if (weapon.isEnergyWeapon()) CustomTurretBeamRenderer.render(renderPose, buffers,
                    weapon.getLaserDistance(index), definition.laserRadius, definition.laserColor);
        } else if (device instanceof CustomThrusterBlockEntity thruster) {
            if (CustomDeviceDefinition.isFlamepointBoneGroup(id)) {
                int index = Integer.parseInt(id.substring(10));
                sampleFlamepoint(thruster, index, samplePose);
                if (thruster.shouldRenderFlame()) CustomTurretBeamRenderer.render(renderPose, buffers,
                        thruster.getRaycastDistance() * 1.5D, definition.flameRadius, definition.flameColor, definition.flameSegments);
            } else if (CustomDeviceDefinition.isTrailpointBoneGroup(id)) {
                int index = Integer.parseInt(id.substring(10));
                sampleTrailpoint(thruster, index, samplePose);
                CustomThrusterTrailRenderer.render(renderPose, thruster, buffers, index);
            }
        }
    }

    public static void render(CustomDeviceDefinition definition, PoseStack poseStack,
                              MultiBufferSource bufferSource, int packedLight) {
        renderInternal(definition, null, null, null, poseStack, bufferSource, packedLight, 0.0F, 0.0F, false, null);
    }

    public static void render(CustomDeviceDefinition definition, PoseStack poseStack,
                              MultiBufferSource bufferSource, int packedLight,
                              float turretPitchRadians, float turretYawRadians) {
        renderInternal(definition, null, null, null, poseStack, bufferSource, packedLight,
                turretPitchRadians, turretYawRadians, true, null);
    }

    public static void render(CustomDeviceDefinition definition, CustomTurretBlockEntity turret,
                              PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                              float turretPitchRadians, float turretYawRadians, Matrix4f blockOrigin) {
        renderInternal(definition, turret, null, poseStack, bufferSource, packedLight,
                turretPitchRadians, turretYawRadians, true, blockOrigin);
    }

    public static void render(CustomDeviceDefinition definition, CustomThrusterBlockEntity thruster,
                              PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, Matrix4f blockOrigin) {
        renderInternal(definition, null, thruster, poseStack, bufferSource, packedLight,
                0.0F, 0.0F, false, blockOrigin);
    }

    public static void render(CustomDeviceDefinition definition, CustomWeaponBlockEntity weapon,
                              PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, Matrix4f blockOrigin) {
        renderInternal(definition, null, null, weapon, poseStack, bufferSource, packedLight,
                0.0F, 0.0F, false, blockOrigin);
    }

    private static void renderInternal(CustomDeviceDefinition definition, CustomTurretBlockEntity turret,
                                       CustomThrusterBlockEntity thruster,
                                       PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                                       float turretPitchRadians, float turretYawRadians,
                                       boolean applyRuntimePose, Matrix4f blockOrigin) {
        renderInternal(definition, turret, thruster, null, poseStack, bufferSource, packedLight,
                turretPitchRadians, turretYawRadians, applyRuntimePose, blockOrigin);
    }

    private static void renderInternal(CustomDeviceDefinition definition, CustomTurretBlockEntity turret,
                                       CustomThrusterBlockEntity thruster, CustomWeaponBlockEntity weapon,
                                       PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                                       float turretPitchRadians, float turretYawRadians,
                                       boolean applyRuntimePose, Matrix4f blockOrigin) {
        var batch = new SmallBatch();
        Set<String> rendered = new HashSet<>();
        for (CustomDeviceDefinition.Bone bone : definition.bones) {
            if (bone.parent.isEmpty()) {
                renderBone(definition, turret, thruster, weapon, bone, poseStack, bufferSource, packedLight, batch, rendered,
                        turretPitchRadians, turretYawRadians, applyRuntimePose, blockOrigin);
            }
        }
        batch.flush(bufferSource,packedLight);
    }

    // Keep animated transforms but request one consumer per texture after immediate VBO draws.
    private static final class SmallBatch {
        private record Part(CustomObjMesh mesh, String material, PoseStack pose) {}
        private final Map<ResourceLocation,java.util.List<Part>> groups = new java.util.LinkedHashMap<>();
        void submit(CustomObjMesh mesh, String material, ResourceLocation texture, PoseStack pose,
                    MultiBufferSource buffers, int light) {
            int count = mesh.vertexCount(material);
            if (count == 0) return;
            if (count >= CustomObjGpu.MIN_VERTICES || com.kodu16.vsie.integration.replay.ReplayAssets.active()) {
                if (material == null) mesh.render(pose,buffers,texture,light);
                else mesh.renderMaterial(pose,buffers,texture,material,light);
                return;
            }
            PoseStack saved = new PoseStack();
            saved.mulPose(pose.last().pose());
            saved.last().normal().set(pose.last().normal());
            groups.computeIfAbsent(texture,key->new java.util.ArrayList<>()).add(new Part(mesh,material,saved));
        }
        void flush(MultiBufferSource buffers,int light) {
            groups.forEach((texture,parts)->{
                var consumer = buffers.getBuffer(WorldObjRenderTypes.world(texture));
                for (var part : parts) {
                    if (part.material == null) part.mesh.render(part.pose,consumer,light);
                    else part.mesh.renderMaterial(part.pose,consumer,part.material,light);
                }
            });
        }
    }

    private static void renderBone(CustomDeviceDefinition definition, CustomTurretBlockEntity turret,
                                   CustomThrusterBlockEntity thruster, CustomWeaponBlockEntity weapon,
                                   CustomDeviceDefinition.Bone bone,
                                   PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                                   SmallBatch batch, Set<String> rendered, float turretPitchRadians, float turretYawRadians,
                                   boolean applyRuntimePose, Matrix4f blockOrigin) {
        if (!rendered.add(bone.id)) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(bone.position[0], bone.position[1], bone.position[2]);
        poseStack.translate(bone.pivot[0], bone.pivot[1], bone.pivot[2]);
        poseStack.mulPose(Axis.ZP.rotationDegrees(bone.rotation[2]));
        poseStack.mulPose(Axis.YP.rotationDegrees(bone.rotation[1]));
        poseStack.mulPose(Axis.XP.rotationDegrees(bone.rotation[0]));
        if (applyRuntimePose) {
            // Function: runtime includes the +Z-to-AeroIE adapter; the editor must preserve authored orientation.
            poseStack.mulPose(Axis.YP.rotation(CustomTurretRuntimePose.yawRadians(bone.id, turretYawRadians)));
            poseStack.mulPose(Axis.XP.rotation(CustomTurretRuntimePose.pitchRadians(bone.id, turretPitchRadians)));
        }
        poseStack.scale(bone.scale[0], bone.scale[1], bone.scale[2]);
        // Samples use block-local matrices; meshes and effects retain their render matrices.
        PoseStack samplePose = poseStack;
        if (blockOrigin != null && (CustomDeviceDefinition.isFirepointBoneGroup(bone.id)
                || CustomDeviceDefinition.isFlamepointBoneGroup(bone.id)
                || CustomDeviceDefinition.isTrailpointBoneGroup(bone.id))) {
            samplePose = new PoseStack();
            samplePose.mulPose(CustomDevicePointTransform.toBlockLocal(blockOrigin, poseStack.last().pose()));
        }
        boolean livePoints = !com.kodu16.vsie.content.worldobj.WorldObjPreviewScope.active();
        if (livePoints && turret != null && CustomDeviceDefinition.isFirepointBoneGroup(bone.id)) {
            int firepointIndex = Integer.parseInt(bone.id.substring("firepoint".length()));
            sampleFirepoint(turret, firepointIndex, samplePose);
            if (turret.isEnergyTurret()) {
                // Function: every beam is emitted in its own animated firepoint bone space.
                CustomTurretBeamRenderer.render(poseStack, bufferSource,
                        turret.getLaserDistance(firepointIndex), definition.laserRadius, definition.laserColor);
            }
        }
        if (livePoints && weapon != null && CustomDeviceDefinition.isFirepointBoneGroup(bone.id)) {
            int firepointIndex = Integer.parseInt(bone.id.substring("firepoint".length()));
            sampleFirepoint(weapon, firepointIndex, samplePose);
            if (weapon.isEnergyWeapon()) {
                // Function: custom weapon beams are drawn from authored firepoints instead of the block center.
                CustomTurretBeamRenderer.render(poseStack, bufferSource,
                        weapon.getLaserDistance(firepointIndex), definition.laserRadius, definition.laserColor);
            }
        }
        if (livePoints && thruster != null && CustomDeviceDefinition.isFlamepointBoneGroup(bone.id)
                && thruster.shouldRenderFlame()) {
            int flamepointIndex = Integer.parseInt(bone.id.substring("flamepoint".length()));
            sampleFlamepoint(thruster, flamepointIndex, samplePose);
            // Function: each authored flamepoint owns a separate beam in the same transformed bone space.
            CustomTurretBeamRenderer.render(poseStack, bufferSource,
                    thruster.getRaycastDistance() * 1.5D, definition.flameRadius,
                    definition.flameColor, definition.flameSegments);
        }
        if (livePoints && thruster != null && CustomDeviceDefinition.isTrailpointBoneGroup(bone.id)) {
            int trailpointIndex = Integer.parseInt(bone.id.substring("trailpoint".length()));
            sampleTrailpoint(thruster, trailpointIndex, samplePose);
            CustomThrusterTrailRenderer.render(poseStack, thruster, bufferSource, trailpointIndex);
        }
        poseStack.translate(-bone.pivot[0], -bone.pivot[1], -bone.pivot[2]);

        if (definition.usesOriginFirepoint() && "root".equals(bone.id) && blockOrigin != null) {
            // A virtual origin emitter supports beams without altering the authored skeleton.
            poseStack.pushPose();
            if (turret != null) {
                poseStack.mulPose(Axis.YP.rotation(CustomTurretRuntimePose.yawRadians("turret", turretYawRadians)));
                poseStack.mulPose(Axis.XP.rotation(CustomTurretRuntimePose.pitchRadians("cannon", turretPitchRadians)));
            }
            // The shared weapon mount already adapts authored +Z to the placed block facing.
            PoseStack originSample = new PoseStack();
            originSample.mulPose(CustomDevicePointTransform.toBlockLocal(blockOrigin, poseStack.last().pose()));
            if (turret != null) renderGeckoPoint(turret, "firepoint1", poseStack, originSample, bufferSource);
            if (weapon != null) renderGeckoPoint(weapon, "firepoint1", poseStack, originSample, bufferSource);
            poseStack.popPose();
        }

        CustomObjMesh mesh = CustomDeviceAssetCache.meshForRender(definition.deviceType, bone.model);
        if (mesh != CustomObjMesh.EMPTY && bone.texture.isBlank()) {
            renderMeshByMaterial(definition.deviceType, bone.model, mesh, poseStack, bufferSource, packedLight,batch);
        } else if (mesh != CustomObjMesh.EMPTY) {
            // Function: an explicit bone texture overrides the OBJ/MTL materials and textures the whole mesh with it.
            ResourceLocation texture = CustomDeviceAssetCache.texture(definition.deviceType, bone.texture, FALLBACK_TEXTURE);
            batch.submit(mesh,null,texture,poseStack,bufferSource,packedLight);
        }
        for (CustomDeviceDefinition.Bone child : definition.bones) {
            if (bone.id.equals(child.parent)) {
                renderBone(definition, turret, thruster, weapon, child, poseStack, bufferSource, packedLight, batch, rendered,
                        turretPitchRadians, turretYawRadians, applyRuntimePose, blockOrigin);
            }
        }
        poseStack.popPose();
    }

    private static void renderMeshByMaterial(String deviceType, String modelPath, CustomObjMesh mesh,
                                             PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, SmallBatch batch) {
        Map<String, String> materialTextures = CustomDeviceAssetCache.materialTextures(deviceType, modelPath);
        String fallbackTexturePath = materialTextures.values().stream()
                .filter(path -> !path.isBlank())
                .findFirst()
                .orElse("");
        // Merge equal-texture materials; per-vertex emissive flags remain intact inside the group.
        Map<ResourceLocation,java.util.List<String>> groups = new java.util.LinkedHashMap<>();
        for (String material : mesh.materials()) {
            String texturePath = materialTextures.getOrDefault(material, fallbackTexturePath);
            ResourceLocation texture = CustomDeviceAssetCache.texture(deviceType, texturePath, FALLBACK_TEXTURE);
            groups.computeIfAbsent(texture,ignored -> new java.util.ArrayList<>()).add(material);
        }
        groups.forEach((texture,materials) -> {
            if (materials.size()==1) batch.submit(mesh,materials.getFirst(),texture,poseStack,bufferSource,packedLight);
            else batch.submit(mesh.grouped(materials),null,texture,poseStack,bufferSource,packedLight);
        });
    }

    private static void sampleFirepoint(CustomTurretBlockEntity turret, int index, PoseStack poseStack) {
        if (turret.getLevel() == null) {
            return;
        }
        long gameTime = turret.getLevel().getGameTime();
        String key = turret.getLevel().dimension().location() + ":" + turret.getBlockPos().asLong() + ":" + index;
        long last = LAST_FIREPOINT_SYNC.getOrDefault(key, Long.MIN_VALUE);
        // Publish each tick to avoid an extra tick of angular lag at long barrels.
        if (last != Long.MIN_VALUE && gameTime >= last && gameTime - last < 1L) {
            return;
        }
        Vector4f local = poseStack.last().pose().transform(new Vector4f(0.0F, 0.0F, 0.0F, 1.0F));
        Vector4f direction = poseStack.last().pose().transform(new Vector4f(0.0F, 0.0F, 1.0F, 0.0F));
        if (!Float.isFinite(local.x) || !Float.isFinite(local.y) || !Float.isFinite(local.z)) {
            return;
        }
        LAST_FIREPOINT_SYNC.put(key, gameTime);
        ModNetworking.sendToServer(new TurretFirePointC2SPacket(
                turret.getBlockPos(), index,
                TurretPointCoordinates.fromLocal(turret.getBlockPos().getX(), turret.getBlockPos().getY(),
                        turret.getBlockPos().getZ(), local.x, local.y, local.z),
                new org.joml.Vector3d(direction.x, direction.y, direction.z)));
    }

    private static void sampleFirepoint(CustomWeaponBlockEntity weapon, int index, PoseStack poseStack) {
        if (weapon.getLevel() == null) {
            return;
        }
        long gameTime = weapon.getLevel().getGameTime();
        String key = weapon.getLevel().dimension().location() + ":weapon:" + weapon.getBlockPos().asLong() + ":" + index;
        long last = LAST_FIREPOINT_SYNC.getOrDefault(key, Long.MIN_VALUE);
        // Publish each tick while keeping repeated frame renders deduplicated.
        if (last != Long.MIN_VALUE && gameTime >= last && gameTime - last < 1L) {
            return;
        }
        Vector4f local = poseStack.last().pose().transform(new Vector4f(0.0F, 0.0F, 0.0F, 1.0F));
        Vector4f direction = poseStack.last().pose().transform(new Vector4f(0.0F, 0.0F, 1.0F, 0.0F));
        if (!Float.isFinite(local.x) || !Float.isFinite(local.y) || !Float.isFinite(local.z)) {
            return;
        }
        LAST_FIREPOINT_SYNC.put(key, gameTime);
        ModNetworking.sendToServer(new TurretFirePointC2SPacket(
                weapon.getBlockPos(), index,
                TurretPointCoordinates.fromLocal(weapon.getBlockPos().getX(), weapon.getBlockPos().getY(),
                        weapon.getBlockPos().getZ(), local.x, local.y, local.z),
                new org.joml.Vector3d(direction.x, direction.y, direction.z)));
    }

    private static void sampleFlamepoint(CustomThrusterBlockEntity thruster, int index, PoseStack poseStack) {
        if (thruster.getLevel() == null) {
            return;
        }
        long gameTime = thruster.getLevel().getGameTime();
        String key = thruster.getLevel().dimension().location() + ":flame:" + thruster.getBlockPos().asLong() + ":" + index;
        long last = LAST_FIREPOINT_SYNC.getOrDefault(key, Long.MIN_VALUE);
        // Flame positions share the same once-per-tick point synchronization contract.
        if (last != Long.MIN_VALUE && gameTime >= last && gameTime - last < 1L) {
            return;
        }
        Vector4f local = poseStack.last().pose().transform(new Vector4f(0.0F, 0.0F, 0.0F, 1.0F));
        Vector4f direction = poseStack.last().pose().transform(new Vector4f(0.0F, 0.0F, 1.0F, 0.0F));
        if (!Float.isFinite(local.x) || !Float.isFinite(local.y) || !Float.isFinite(local.z)) {
            return;
        }
        LAST_FIREPOINT_SYNC.put(key, gameTime);
        ModNetworking.sendToServer(new TurretFirePointC2SPacket(
                thruster.getBlockPos(), index,
                TurretPointCoordinates.fromLocal(thruster.getBlockPos().getX(), thruster.getBlockPos().getY(),
                        thruster.getBlockPos().getZ(), local.x, local.y, local.z),
                new org.joml.Vector3d(direction.x, direction.y, direction.z)));
    }

    private static void sampleTrailpoint(CustomThrusterBlockEntity thruster, int index, PoseStack poseStack) {
        Vector4f local = poseStack.last().pose().transform(new Vector4f(0.0F, 0.0F, 0.0F, 1.0F));
        if (!Float.isFinite(local.x) || !Float.isFinite(local.y) || !Float.isFinite(local.z)) {
            return;
        }
        thruster.setTrailPoint(index, TurretPointCoordinates.fromLocal(thruster.getBlockPos().getX(), thruster.getBlockPos().getY(),
                thruster.getBlockPos().getZ(), local.x, local.y, local.z));
    }
}
