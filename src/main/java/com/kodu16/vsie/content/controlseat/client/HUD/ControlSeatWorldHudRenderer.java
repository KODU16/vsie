package com.kodu16.vsie.content.controlseat.client.HUD;

import com.kodu16.vsie.content.controlseat.ActiveWeaponHudInfo;
import com.kodu16.vsie.content.controlseat.ControlSeatCoupling;
import com.kodu16.vsie.content.controlseat.block.ControlSeatBlockEntity;
import com.kodu16.vsie.content.controlseat.client.ControlSeatClientData;
import com.kodu16.vsie.content.controlseat.client.Input.ClientDataManager;
import com.kodu16.vsie.content.controlseat.entity.ControlSeatMountEntity;
import com.kodu16.vsie.content.controlseat.functions.ShipAnglePainter;
import com.kodu16.vsie.foundation.ServerShipUtils;
import com.kodu16.vsie.integration.deepspace.DeepSpaceHudBridge;
import com.kodu16.vsie.integration.deepspace.DeepSpaceHudRenderer;
import com.kodu16.vsie.registries.vsieKeyMappings;
import com.kodu16.vsie.vsie;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(value = Dist.CLIENT, modid = vsie.ID, bus = EventBusSubscriber.Bus.GAME)
@SuppressWarnings("removal")
public class ControlSeatWorldHudRenderer {
    private static final Minecraft mc = Minecraft.getInstance();

    private static final float HUD_VIEW_DISTANCE = 0.9F;
    private static final float HUD_EYE_HEIGHT_FROM_MOUNT = 1.87F;
    private static final int HUD_MARKER_LIGHT = LightTexture.FULL_BRIGHT;
    // Function: world-space HUD needs substantially higher alpha than the old GUI overlay, otherwise most elements become nearly invisible.
    private static final int TEXT_ALPHA = 0xD8;
    private static final int STATUS_TEXT_ALPHA = 0xC0;

    private static final int MAIN_COLOR = FastColor.ARGB32.color(TEXT_ALPHA, 0x00, 0xFF, 0x99);
    private static final int SUB_COLOR = FastColor.ARGB32.color(TEXT_ALPHA, 0x00, 0x66, 0x33);
    private static final int WARP_COLOR = FastColor.ARGB32.color(TEXT_ALPHA, 0x33, 0xAA, 0xFF);
    private static final int WARP_WARNING_COLOR = FastColor.ARGB32.color(TEXT_ALPHA, 0xFF, 0x22, 0x33);
    private static final int POWER_WARNING_COLOR = FastColor.ARGB32.color(0xC0, 0xFF, 0x44, 0x44);
    private static final int KEY_COLOR = FastColor.ARGB32.color(TEXT_ALPHA, 0xFF, 0xFF, 0xFF);
    private static final int ASSIST_LOCK_COLOR = FastColor.ARGB32.color(0x90, 0xFF, 0x22, 0x33);
    private static final int WHITE = FastColor.ARGB32.color(STATUS_TEXT_ALPHA, 0xBB, 0xBB, 0xBB);
    private static final int MAIN_COLOR_FUEL = FastColor.ARGB32.color(STATUS_TEXT_ALPHA, 0xFF, 0xAA, 0x11);
    private static final int MAIN_COLOR_E710 = FastColor.ARGB32.color(STATUS_TEXT_ALPHA, 0x66, 0x11, 0x88);
    private static final int MAIN_COLOR_WARP_E710_COST = FastColor.ARGB32.color(STATUS_TEXT_ALPHA, 0xFF, 0x22, 0x33);
    private static final int MAIN_COLOR_SHIELD = FastColor.ARGB32.color(STATUS_TEXT_ALPHA, 0x00, 0x55, 0xFF);

    private static final int MODE_BUTTON_WIDTH = CouplingHudLayout.MIN_BUTTON_WIDTH;
    private static final int COUPLING_COLOR = FastColor.ARGB32.color(TEXT_ALPHA,0x8A,0xD8,0xFF);
    private static final int COUPLING_DIM_COLOR = FastColor.ARGB32.color(TEXT_ALPHA,0x38,0x58,0x68);
    private static final int MODE_BUTTON_HEIGHT = 10;
    private static final int SIDEARC_RADIUS = 60;
    private static final int SIDEARC_THICKNESS = 2;
    private static final int FUEL_BAR_RADIUS = SIDEARC_RADIUS + 4;
    private static final float HUD_TEXT_SCALE = 0.7f;
    private static final float ANGLE_TEXT_SCALE = 0.55F;
    private static final float SMALL_ANGLE_TEXT_SCALE = 0.5F;
    private static final Map<KeyMapping, CachedKeyText> KEY_TEXT_CACHE = new IdentityHashMap<>();
    private static long lastHudRenderTimeNanos = -1L;
    // Reuse backing memory across frames. Shapes submit once, while text batches by font atlas instead of per widget.
    private static final ByteBufferBuilder HUD_GEOMETRY_MEMORY = new ByteBufferBuilder(65536);
    private static final MultiBufferSource.BufferSource HUD_TEXT_BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(32768));
    private static BufferBuilder hudGeometry;
    private static float hudEdgeFeather;
    // Reuse text commands too: glyph-atlas changes must not flush labels before the panel backgrounds are submitted.
    private static final List<HudTextCommand> HUD_TEXT_COMMANDS = new ArrayList<>();
    private static int hudTextCount;
    private static final class HudTextCommand {
        String text;
        float x,y;
        int color;
        final Matrix4f matrix=new Matrix4f();
    }

    private record HudSeatContext(ControlSeatBlockEntity controlSeat, BlockPos seatPos) {
    }

    // Captured once after camera setup. Never retain Sable's mutable cached renderPose across render passes.
    private record HudCameraFrame(ClientLevel level, Camera camera, BlockPos seatPos, Matrix4d shipToWorld) {}
    private static HudCameraFrame cameraFrame;

    public static void captureCameraFrame(Camera camera) {
        // Preview/portal cameras must not replace the main world's already captured seat frame.
        if (camera != mc.gameRenderer.getMainCamera()) return;
        cameraFrame=null;
        Player player=mc.player;
        if (player == null || mc.level == null) return;
        var context=resolveHudSeatContext(player,ClientDataManager.getClientData(player));
        if (context == null) return;
        SubLevel ship=ServerShipUtils.getSubLevelAtBlockPos(mc.level,context.seatPos());
        Matrix4d transform=new Matrix4d();
        // Match the exact pose source used by Sable's camera position and inherited camera rotation.
        if (ship instanceof ClientSubLevel client) client.renderPose().bakeIntoMatrix(transform);
        else if (ship != null) ship.logicalPose().bakeIntoMatrix(transform);
        cameraFrame=new HudCameraFrame(mc.level,camera,context.seatPos(),transform);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Player player = mc.player;
        if (player == null || mc.level == null) {
            // Release the previous world's frame when disconnecting; never reuse it in another dimension/session.
            cameraFrame=null;
            return;
        }
        if (player.getVehicle() instanceof ControlSeatMountEntity
                && vsieKeyMappings.KEY_ACTIVATE_HYPER_RELAY.consumeClick()) {
            DeepSpaceHudBridge.requestHyperRelayJump();
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            return;
        }
        if (mc.options.hideGui) {
            return;
        }

        Player player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }

        ControlSeatClientData data = ClientDataManager.getClientData(player);
        if (usesLockedScreenHud(player,data)) return;
        HudSeatContext hudSeatContext = resolveHudSeatContext(player, data);
        if (hudSeatContext == null) {
            return;
        }
        BlockPos controlSeatPos = hudSeatContext.seatPos();
        HudCameraFrame frame=cameraFrame;
        // A remount/dimension change after camera setup must not reuse another seat's or level's cached transform.
        if (frame == null || frame.level()!=mc.level || frame.camera()!=event.getCamera()
                || !frame.seatPos().equals(controlSeatPos)) return;

        DeltaTracker partialTick = event.getPartialTick();
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int screenCenterX = sw / 2;
        int screenCenterY = sh / 2;

        BlockState seatState=mc.level.getBlockState(controlSeatPos);
        Direction facing=seatState.hasProperty(BlockStateProperties.FACING) ? seatState.getValue(BlockStateProperties.FACING) : Direction.NORTH;
        Vec3 localMount=ControlSeatMountEntity.getSeatMountPosition(controlSeatPos,seatState);
        Vector3d localForward=new Vector3d(facing.getOpposite().getStepX(),facing.getOpposite().getStepY(),facing.getOpposite().getStepZ());
        // All perspectives use the same authored seat-space anchor, including unlocked first-person and detached views.
        Vector3d localAnchor=new Vector3d(localMount.x,localMount.y,localMount.z)
                .add(0,HUD_EYE_HEIGHT_FROM_MOUNT,0).fma(HUD_VIEW_DISTANCE,localForward);
        Vec3 cameraPos=event.getCamera().getPosition();
        Matrix4d panel=ControlSeatHudTransform.cameraRelative(frame.shipToWorld(),localAnchor,localForward,
                new Vector3d(cameraPos.x,cameraPos.y,cameraPos.z));
        if (panel == null) return;
        PoseStack poseStack = event.getPoseStack();
        float hudWorldScale = computeHudWorldScale(sh);

        poseStack.pushPose();
        try {
            // Only the small camera-relative result is converted to floats; no large plot/world translation enters PoseStack.
            poseStack.mulPose(new Matrix4f(panel));
            poseStack.scale(hudWorldScale, -hudWorldScale, hudWorldScale);
            drawBufferedPanel(poseStack,data,sw,sh,partialTick,false);
        } finally {
            poseStack.popPose();
        }
    }

    @SubscribeEvent
    public static void onRenderLockedHud(RenderGuiLayerEvent.Post event) {
        if (!VanillaGuiLayers.HOTBAR.equals(event.getName()) || mc.options.hideGui) return;
        Player player=mc.player;
        if (player == null || mc.level == null) return;
        ControlSeatClientData data=ClientDataManager.getClientData(player);
        if (!usesLockedScreenHud(player,data) || resolveHudSeatContext(player,data) == null) return;
        int width=mc.getWindow().getGuiScaledWidth(),height=mc.getWindow().getGuiScaledHeight();
        // Flush earlier GUI layers once, then reuse exactly the world panel's colors, geometry and text layout.
        event.getGuiGraphics().flush();
        PoseStack stack=event.getGuiGraphics().pose();
        stack.pushPose();
        try {
            stack.translate(width/2,height/2,0);
            drawBufferedPanel(stack,data,width,height,event.getPartialTick(),true);
        } finally { stack.popPose(); }
    }

    private static boolean usesLockedScreenHud(Player player,ControlSeatClientData data) {
        // Only the seated, view-locked pilot gets the stable screen panel; every other observer sees the seat plane.
        return data.isViewLocked() && player.getVehicle() instanceof ControlSeatMountEntity;
    }

    private static void drawBufferedPanel(PoseStack stack,ControlSeatClientData data,int width,int height,
                                          DeltaTracker partialTick,boolean screenSpace) {
        // Feather by physical pixel size, independently of GUI scale; seat-space rendering retains its existing geometry.
        hudEdgeFeather=screenSpace ? (float)(1.25 / mc.getWindow().getGuiScale()) : 0;
        boolean warp=data.isWarpPreparing || data.hasPendingWarpTeleport;
        float alpha=computeSmoothingAlpha(computeFrameDeltaSeconds(),10f);
        data.smoothEnergyRatio=smoothExp(data.smoothEnergyRatio,ratio(data.energyavalible,data.energytotal),alpha);
        data.smoothFuelRatio=smoothExp(data.smoothFuelRatio,ratio(data.fuelavalible,data.fueltotal),alpha);
        data.smoothE710Ratio=smoothExp(data.smoothE710Ratio,ratio(data.e710avalible,data.fueltotal),alpha);
        data.smoothWarpE710CostRatio=smoothExp(data.smoothWarpE710CostRatio,warp ? ratio(data.warpE710CostMb,data.fueltotal) : 0,alpha);
        data.smoothShieldRatio=smoothExp(data.smoothShieldRatio,ratio(data.shieldavalible,data.shieldtotal),alpha);
        data.throttleTargetRatio=Mth.clamp((data.throttle+100f)/200f,0,1);
        data.smoothThrottle=smoothExp(data.smoothThrottle,data.throttleTargetRatio,alpha);
        beginHudRender();
        hudTextCount=0;
        hudGeometry=new BufferBuilder(HUD_GEOMETRY_MEMORY,VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        try {
            renderHudPanel(stack,HUD_TEXT_BUFFERS,data,width/2,height/2,width,height,partialTick,computeVisualThrottle(data),warp,alpha);
            // One shape upload for the entire panel, followed by the batched font atlases. Never flush vanilla world buffers.
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferUploader.drawWithShader(hudGeometry.buildOrThrow());
            for (int i=0;i<hudTextCount;i++) {
                HudTextCommand command=HUD_TEXT_COMMANDS.get(i);
                mc.font.drawInBatch(command.text,command.x,command.y,command.color,false,command.matrix,
                        HUD_TEXT_BUFFERS,Font.DisplayMode.SEE_THROUGH,0,HUD_MARKER_LIGHT);
            }
            HUD_TEXT_BUFFERS.endBatch();
        } finally {
            for (int i=0;i<hudTextCount;i++) HUD_TEXT_COMMANDS.get(i).text=null;
            hudTextCount=0;
            hudGeometry=null;
            hudEdgeFeather=0;
            endHudRender();
        }
    }

    private static HudSeatContext resolveHudSeatContext(Player player, ControlSeatClientData data) {
        ClientLevel level = mc.level;
        if (level == null) {
            return null;
        }

        BlockPos seatPos = null;
        if (player.getVehicle() instanceof ControlSeatMountEntity mountEntity) {
            seatPos = mountEntity.getBoundBlockPos();
            data.bindSeat(seatPos);
            data.rememberHudSeat(seatPos);
        } else {
            seatPos = data.getLastHudSeatPos();
        }

        if (seatPos == null) {
            return null;
        }

        BlockEntity blockEntity = level.getBlockEntity(seatPos);
        if (!(blockEntity instanceof ControlSeatBlockEntity controlSeat)) {
            data.clearLastHudSeat();
            return null;
        }

        return new HudSeatContext(controlSeat, seatPos);
    }

    private static float computeHudWorldScale(int guiScaledHeight) {
        float safeHeight = Math.max(guiScaledHeight, 1);
        float fovDegrees = mc.options.fov().get().floatValue();
        double halfFovRadians = 0.5D * fovDegrees * Mth.DEG_TO_RAD;
        // Function: convert old GUI pixel offsets into a fixed seat-space panel that keeps the same apparent size when view-locked.
        return (float) ((2.0D * HUD_VIEW_DISTANCE * Math.tan(halfFovRadians)) / safeHeight);
    }

    private static void renderHudPanel(PoseStack poseStack,
                                       MultiBufferSource.BufferSource buffers,
                                       ControlSeatClientData data,
                                       int screenCenterX,
                                       int screenCenterY,
                                       int sw,
                                       int sh,
                                       DeltaTracker partialTick,
                                       int visualThrottle,
                                       boolean showWarpE710Bar,
                                       float hudAlpha) {
        int centerX = sw / 2;
        int centerY = sh / 2;
        int baseY = sh / 6;

        renderDecorative(poseStack, data, screenCenterX, screenCenterY, sw, sh, visualThrottle, showWarpE710Bar);

        int throttleCenterX = centerX - (3 * centerX / 10);
        int throttleY = centerY + (centerY / 3);
        int throttleBarLeftX = throttleCenterX - 25;
        drawRightText(poseStack, buffers, visualThrottle + "%", throttleBarLeftX - 8, throttleY - 4, MAIN_COLOR, screenCenterX, screenCenterY);
        // Reserve the maximum normal percentage width: 0, 100 and -100 never move the U square.
        int textWidth=Math.round(mc.font.width("-100%")*HUD_TEXT_SCALE);
        drawCouplingBadge(poseStack,buffers,vsieKeyMappings.KEY_COUPLE_THROTTLE,
                CouplingHudLayout.throttleBadgeX(throttleBarLeftX-8,textWidth),throttleY,
                (data.couplingModes & ControlSeatCoupling.THROTTLE)!=0,screenCenterX,screenCenterY);

        int switchBaseX = throttleCenterX;
        int switchY = throttleY + 22;
        int buttonWidth = computeModeButtonWidth();
        int switchGapX = buttonWidth + 18;
        int switchGapY = 18;
        int leftSwitchX = switchBaseX - switchGapX / 2;
        int rightSwitchX = switchBaseX + switchGapX / 2;
        // Pack vehicle controls into the vacated flight-control cells, preserving their original order.
        HudSeatContext context = resolveHudSeatContext(mc.player, data);
        boolean flightControls = context == null || context.controlSeat().allowsDirectBodyControl();
        if (flightControls) {
            drawKeyedSwitch(poseStack, buffers, "Shield", vsieKeyMappings.KEY_TOGGLE_SHIELD, leftSwitchX, switchY, data.shieldon, data.isShieldOverloaded, buttonWidth, MODE_BUTTON_HEIGHT, screenCenterX, screenCenterY);
            drawKeyedSwitch(poseStack, buffers, "Force", vsieKeyMappings.KEY_TOGGLE_FORCE_ASSIST, rightSwitchX, switchY, data.isforceassiston, data.isForceAssistSuppressedByAccelerator, buttonWidth, MODE_BUTTON_HEIGHT, screenCenterX, screenCenterY);
            drawKeyedSwitch(poseStack, buffers, "Torque", vsieKeyMappings.KEY_TOGGLE_TORQUE_ASSIST, leftSwitchX, switchY + switchGapY, data.istorqueassiston, false, buttonWidth, MODE_BUTTON_HEIGHT, screenCenterX, screenCenterY);
            drawKeyedSwitch(poseStack, buffers, "AntiG", vsieKeyMappings.KEY_TOGGLE_ANTI_GRAVITY, rightSwitchX, switchY + switchGapY, data.isantigravityon, false, buttonWidth, MODE_BUTTON_HEIGHT, screenCenterX, screenCenterY);
            // The square shares the green frame's top, bottom and left borders, including when its mode is inactive.
            drawCouplingBadge(poseStack,buffers,vsieKeyMappings.KEY_COUPLE_FORCE,CouplingHudLayout.badgeX(rightSwitchX,buttonWidth),switchY+2,
                    (data.couplingModes & ControlSeatCoupling.FORCE)!=0,screenCenterX,screenCenterY);
            drawCouplingBadge(poseStack,buffers,vsieKeyMappings.KEY_COUPLE_TORQUE,CouplingHudLayout.badgeX(leftSwitchX,buttonWidth),switchY+switchGapY+2,
                    (data.couplingModes & ControlSeatCoupling.TORQUE)!=0,screenCenterX,screenCenterY);
            drawWarpSwitch(poseStack, buffers, data, leftSwitchX, switchY + switchGapY * 2, screenCenterX, screenCenterY);
            drawKeyedSwitch(poseStack, buffers, "Level", vsieKeyMappings.KEY_TOGGLE_AUTO_LEVEL, rightSwitchX, switchY + switchGapY * 2, data.isAutoLevelOn, data.isWarpPreparing || data.hasPendingWarpTeleport, MODE_BUTTON_WIDTH, MODE_BUTTON_HEIGHT, screenCenterX, screenCenterY);
            if (DeepSpaceHudBridge.available()) {
                drawKeyedSwitch(poseStack, buffers, "DeepSpace", vsieKeyMappings.KEY_TOGGLE_DEEPSPACE_HUD,
                        leftSwitchX, switchY + switchGapY * 3, DeepSpaceHudRenderer.isEnabled(), false,
                        MODE_BUTTON_WIDTH, MODE_BUTTON_HEIGHT, screenCenterX, screenCenterY);
                drawHyperRelaySwitch(poseStack, buffers, rightSwitchX, switchY + switchGapY * 3, screenCenterX, screenCenterY);
            }
        } else {
            drawKeyedSwitch(poseStack, buffers, "Shield", vsieKeyMappings.KEY_TOGGLE_SHIELD,
                    leftSwitchX, switchY, data.shieldon, data.isShieldOverloaded, buttonWidth, MODE_BUTTON_HEIGHT, screenCenterX, screenCenterY);
            drawWarpSwitch(poseStack, buffers, data, rightSwitchX, switchY, screenCenterX, screenCenterY);
            if (DeepSpaceHudBridge.available()) {
                drawKeyedSwitch(poseStack, buffers, "DeepSpace", vsieKeyMappings.KEY_TOGGLE_DEEPSPACE_HUD,
                        leftSwitchX, switchY + switchGapY, DeepSpaceHudRenderer.isEnabled(), false,
                        MODE_BUTTON_WIDTH, MODE_BUTTON_HEIGHT, screenCenterX, screenCenterY);
                drawHyperRelaySwitch(poseStack, buffers, rightSwitchX, switchY + switchGapY, screenCenterX, screenCenterY);
            }
        }

        int rightArcCenterX = centerX + (3 * centerX / 10);
        int rightInfoY = throttleY - 16;
        drawCenteredText(poseStack, buffers, formatSpeedText(data.shipSpeed), rightArcCenterX, rightInfoY, MAIN_COLOR, HUD_TEXT_SCALE, screenCenterX, screenCenterY);
        drawCenteredText(poseStack, buffers, formatCoordinatesText(data.structureCenterWorld), rightArcCenterX, rightInfoY + 10, MAIN_COLOR, HUD_TEXT_SCALE, screenCenterX, screenCenterY);
        int channelY = rightInfoY + 28;
        drawSwitch(poseStack, buffers, "1", rightArcCenterX - 24, channelY, data.channel1, 10, 10, screenCenterX, screenCenterY);
        drawSwitch(poseStack, buffers, "2", rightArcCenterX - 8, channelY, data.channel2, 10, 10, screenCenterX, screenCenterY);
        drawSwitch(poseStack, buffers, "3", rightArcCenterX + 8, channelY, data.channel3, 10, 10, screenCenterX, screenCenterY);
        drawSwitch(poseStack, buffers, "4", rightArcCenterX + 24, channelY, data.channel4, 10, 10, screenCenterX, screenCenterY);
        drawActiveWeaponCooldowns(poseStack, buffers, data, centerX, centerY, hudAlpha, screenCenterX, screenCenterY);

        Vector3d interpolatedFacing = data.getInterpolatedShipFacing(partialTick);
        Vector3d interpolatedUp = data.getInterpolatedShipUp(partialTick);
        double[] angles = ShipAnglePainter.getDirectedAnglesToAxes(new Vec3(interpolatedFacing.x, interpolatedFacing.y, interpolatedFacing.z));
        double pitchDeg = ShipAnglePainter.getPitchDegrees(interpolatedFacing, interpolatedUp);
        drawAngleLine(poseStack, buffers, interpolatedFacing, centerX, baseY + 10, MAIN_COLOR, screenCenterX, screenCenterY);
        drawCenteredText(poseStack, buffers, String.valueOf((int) angles[0]), centerX, baseY + 5, MAIN_COLOR, HUD_TEXT_SCALE, screenCenterX, screenCenterY);

        int leftArcCenterX = centerX - centerX / 20;
        int pitchBarX = leftArcCenterX - 82;
        drawPitchLineCompact(poseStack, buffers, pitchDeg, pitchBarX, centerY, MAIN_COLOR, screenCenterX, screenCenterY);
        // Function: place the G-force readout beside the pitch ladder so it no longer overlaps the right-side weapon cooldown list.
        drawRightText(poseStack, buffers, formatGForceText(data.seatGForce), pitchBarX - 18, centerY - 4, MAIN_COLOR, screenCenterX, screenCenterY);

        if (data.energyavalible <= 0) {
            drawCenteredText(poseStack, buffers, "NO BATTERY POWER", centerX, centerY + 52, POWER_WARNING_COLOR, HUD_TEXT_SCALE, screenCenterX, screenCenterY);
        } else if (!showWarpE710Bar && data.fuelavalible <= 0) {
            // Function: no thruster fuel is a flight warning, but shield-only systems can still run from battery power.
            drawCenteredText(poseStack, buffers, "NO FUEL", centerX, centerY + 52, POWER_WARNING_COLOR, HUD_TEXT_SCALE, screenCenterX, screenCenterY);
        }
    }

    private static void renderDecorative(PoseStack poseStack,
                                         ControlSeatClientData data,
                                         int screenCenterX,
                                         int screenCenterY,
                                         int sw,
                                         int sh,
                                         int visualThrottle,
                                         boolean showWarpE710Bar) {
        int centerX = sw / 2;
        int centerY = sh / 2;

        float energyAngle = -210 + 60 * data.smoothEnergyRatio;
        drawStatusArc(poseStack, centerX - centerX / 20, centerY, SIDEARC_RADIUS, SIDEARC_THICKNESS, MAIN_COLOR, -210, energyAngle, screenCenterX, screenCenterY);
        drawStatusArc(poseStack, centerX - centerX / 20, centerY, SIDEARC_RADIUS, SIDEARC_THICKNESS, WHITE, energyAngle, -150, screenCenterX, screenCenterY);

        drawFuelStatusArc(poseStack, centerX - centerX / 20 - 2, centerY, data.smoothFuelRatio, data.smoothE710Ratio, data.smoothWarpE710CostRatio, showWarpE710Bar, screenCenterX, screenCenterY);

        float shieldAngle = 30 - 60 * data.smoothShieldRatio;
        drawStatusArc(poseStack, centerX + centerX / 20, centerY, SIDEARC_RADIUS, SIDEARC_THICKNESS, MAIN_COLOR_SHIELD, shieldAngle, 30, screenCenterX, screenCenterY);
        drawStatusArc(poseStack, centerX + centerX / 20, centerY, SIDEARC_RADIUS, SIDEARC_THICKNESS, WHITE, -30, shieldAngle, screenCenterX, screenCenterY);
        drawStatusArc(poseStack, centerX + centerX / 20 + 2, centerY, SIDEARC_RADIUS + 4, SIDEARC_THICKNESS, WHITE, -31, 31, screenCenterX, screenCenterY);

        int throttleY = centerY + (centerY / 3);
        drawThickLine(poseStack, centerX - (3 * centerX / 10) - 25, throttleY, centerX - (3 * centerX / 10) + 25, throttleY, 4, SUB_COLOR, screenCenterX, screenCenterY);
        drawThickLine(poseStack, centerX - (3 * centerX / 10), throttleY, centerX - (3 * centerX / 10) + (int) (0.25 * visualThrottle), throttleY, 4, MAIN_COLOR, screenCenterX, screenCenterY);

        if (data.isWarpPreparing) {
            // Function: warp auto-alignment uses the same center-line shape as mouse control, but is colored blue.
            drawControlLine(poseStack, centerX, centerY,
                    data.warpAlignmentControlX, data.warpAlignmentControlY,
                    WARP_COLOR, screenCenterX, screenCenterY);
        } else if (!data.hasPendingWarpTeleport) {
            drawControlLine(poseStack, centerX, centerY, data.mouseYawCommand, data.mousePitchCommand, MAIN_COLOR, screenCenterX, screenCenterY);
        }
    }

    private static void drawControlLine(PoseStack poseStack, int centerX, int centerY, double controlX, double controlY, int color, int screenCenterX, int screenCenterY) {
        // Display the exact filtered command linearly, so HUD deflection agrees with requested turn rate.
        double deltax = Mth.clamp(controlX, -1, 1) * 32;
        double deltay = Mth.clamp(controlY, -1, 1) * 32;
        drawThickLine(poseStack, centerX, centerY, (int) (centerX + deltax), (int) (centerY + deltay), 1, color, screenCenterX, screenCenterY);
    }

    private static void drawFuelStatusArc(PoseStack poseStack, int cx, int cy,
                                          float fuelPercent, float e710Percent,
                                          float warpE710CostPercent, boolean showWarpE710Bar,
                                          int screenCenterX, int screenCenterY) {
        float startAngle = -211f;
        float endAngle = -149f;
        float span = endAngle - startAngle;
        if (!showWarpE710Bar) {
            float fuelRatio = Math.max(0f, Math.min(1f, fuelPercent));
            float fuelEndAngle = startAngle + span * fuelRatio;
            drawStatusArc(poseStack, cx, cy, FUEL_BAR_RADIUS, SIDEARC_THICKNESS, MAIN_COLOR_FUEL, startAngle, fuelEndAngle, screenCenterX, screenCenterY);
            drawStatusArc(poseStack, cx, cy, FUEL_BAR_RADIUS, SIDEARC_THICKNESS, WHITE, fuelEndAngle, endAngle, screenCenterX, screenCenterY);
            return;
        }

        float e710Ratio = Math.max(0f, Math.min(1f, e710Percent));
        float e710EndAngle = startAngle + span * e710Ratio;
        drawStatusArc(poseStack, cx, cy, FUEL_BAR_RADIUS, SIDEARC_THICKNESS, MAIN_COLOR_E710, startAngle, e710EndAngle, screenCenterX, screenCenterY);
        drawStatusArc(poseStack, cx, cy, FUEL_BAR_RADIUS, SIDEARC_THICKNESS, WHITE, e710EndAngle, endAngle, screenCenterX, screenCenterY);
        if (warpE710CostPercent > 0f && e710EndAngle > startAngle) {
            float visibleCostRatio = Math.max(0f, Math.min(e710Ratio, warpE710CostPercent));
            float costStartAngle = Math.max(startAngle, e710EndAngle - span * visibleCostRatio);
            drawStatusArc(poseStack, cx, cy, FUEL_BAR_RADIUS + 1, 1, MAIN_COLOR_WARP_E710_COST, costStartAngle, e710EndAngle, screenCenterX, screenCenterY);
        }
    }

    private static void drawStatusArc(PoseStack poseStack, int cx, int cy, int radius, int thickness, int color, float startAngleDeg, float endAngleDeg, int screenCenterX, int screenCenterY) {
        drawPartialArc(poseStack, cx - screenCenterX, cy - screenCenterY, radius, thickness, color, startAngleDeg, endAngleDeg);
    }

    private static void drawAngleLine(PoseStack poseStack, MultiBufferSource.BufferSource buffers, Vector3d shipFacing, int centerX, int baseY, int color, int screenCenterX, int screenCenterY) {
        double yawDeg = ShipAnglePainter.getDirectedAnglesToAxes(new Vec3(shipFacing.x, shipFacing.y, shipFacing.z))[0];
        yawDeg = yawDeg % 360;
        if (yawDeg < 0) {
            yawDeg += 360;
        }

        int ticksEachSide = 8;
        double pxPer10Deg = 5.0;
        double fracOffset = (yawDeg % 10.0) * (pxPer10Deg / 10.0);
        double highlightRadius = 5.0;
        int cardinalColor = 0xFF88DDFF;
        int cardinalLength = 2;
        int cardinalThickness = 2;

        int[] cardinalAngles = {0, 90, 180, 270};
        String[] cardinalLabels = {"N", "E", "S", "W"};

        for (int i = 0; i < 4; i++) {
            double targetAngle = cardinalAngles[i];
            double delta = ((targetAngle - yawDeg + 180 + 360) % 360) - 180;
            double screenOffset = delta * pxPer10Deg / 10.0;
            int xPos = centerX + (int) Math.round(screenOffset);
            int lineTop = baseY - cardinalLength;
            int lineBottom = baseY + cardinalLength + 1;
            if (Math.abs(screenOffset) < centerX * 0.15) {
                drawThickLine(poseStack, xPos, lineTop, xPos, lineBottom, cardinalThickness, cardinalColor, screenCenterX, screenCenterY);
                drawCenteredText(poseStack, buffers, cardinalLabels[i], xPos, baseY + 5, 0xFFCCFFFF, 1.0F, screenCenterX, screenCenterY);
            }
        }

        for (int i = -ticksEachSide; i <= ticksEachSide; i++) {
            double angle = yawDeg + i * 10.0;
            double normalized = ((angle % 360) + 360) % 360;
            if (isCardinal(normalized)) {
                continue;
            }

            double xOffset = i * pxPer10Deg - fracOffset;
            int xPos = centerX + (int) Math.round(xOffset);
            double deltaDeg = Math.abs(normalized - yawDeg);
            deltaDeg = Math.min(deltaDeg, 360 - deltaDeg);
            float t = (float) Math.max(0.0, Math.min(1.0, deltaDeg / highlightRadius));
            float smoothT = t * t;
            float strength = 1.0f - smoothT;

            int finalColor = lerpColor(color, cardinalColor, strength);
            int lineLength = Math.round(1 + strength);
            int thickness = Math.round(1 + strength);
            int alpha = Math.round(100 + strength * 155);
            finalColor = (finalColor & 0x00FFFFFF) | (alpha << 24);
            drawThickLine(poseStack, xPos, baseY - lineLength, xPos, baseY + lineLength + 1, thickness, finalColor, screenCenterX, screenCenterY);
        }
    }

    private static void drawPitchLineCompact(PoseStack poseStack, MultiBufferSource.BufferSource buffers, double pitchDeg, int barX, int centerY, int color, int screenCenterX, int screenCenterY) {
        pitchDeg = Math.max(-90.0, Math.min(90.0, pitchDeg));
        int ticksEachSide = 8;
        double pxPer10Deg = 2.5;
        double fracOffset = (pitchDeg % 10.0) * (pxPer10Deg / 10.0);
        int minorHalfLength = 2;
        int majorHalfLength = 4;
        int majorColor = 0xFF88DDFF;

        drawCenteredText(poseStack, buffers, formatSignedAngle(Math.round(pitchDeg)), barX, centerY - 30, color, ANGLE_TEXT_SCALE, screenCenterX, screenCenterY);
        for (int i = -ticksEachSide; i <= ticksEachSide; i++) {
            double angle = pitchDeg + i * 10.0;
            if (angle < -90.0 || angle > 90.0) {
                continue;
            }
            int yPos = centerY + (int) Math.round(i * pxPer10Deg - fracOffset);
            drawThickLine(poseStack, barX - minorHalfLength, yPos, barX + minorHalfLength, yPos, 1, color, screenCenterX, screenCenterY);
        }

        int[] majorAngles = {-90, 0, 90};
        for (int majorAngle : majorAngles) {
            double delta = majorAngle - pitchDeg;
            int yPos = centerY + (int) Math.round(delta * pxPer10Deg / 10.0);
            if (Math.abs(yPos - centerY) > ticksEachSide * pxPer10Deg + 4) {
                continue;
            }
            drawThickLine(poseStack, barX - majorHalfLength, yPos, barX + majorHalfLength, yPos, 1, majorColor, screenCenterX, screenCenterY);
            drawCenteredText(poseStack, buffers, String.valueOf(majorAngle), barX - 12, yPos - 2, 0xFFCCFFFF, SMALL_ANGLE_TEXT_SCALE, screenCenterX, screenCenterY);
        }
    }

    private static void drawActiveWeaponCooldowns(PoseStack poseStack, MultiBufferSource.BufferSource buffers, ControlSeatClientData data, int centerX, int centerY, float hudAlpha, int screenCenterX, int screenCenterY) {
        int rightStatusArcRight = centerX + centerX / 20 + 68;
        int startX = rightStatusArcRight + 10;
        int startY = centerY - 18;
        int lineHeight = 14;
        int barWidth = 52;
        int barHeight = 4;
        int textBarGap = 6;

        while (data.smoothWeaponCooldownRatios.size() < data.activeWeaponHudInfos.size()) {
            data.smoothWeaponCooldownRatios.add(0f);
        }
        while (data.smoothWeaponCooldownRatios.size() > data.activeWeaponHudInfos.size()) {
            data.smoothWeaponCooldownRatios.remove(data.smoothWeaponCooldownRatios.size() - 1);
        }

        for (int i = 0; i < data.activeWeaponHudInfos.size(); i++) {
            ActiveWeaponHudInfo info = data.activeWeaponHudInfos.get(i);
            int rowY = startY + i * lineHeight;
            int weaponStatusColor = info.fireReady ? MAIN_COLOR : WARP_WARNING_COLOR;
            drawLeftText(poseStack, buffers, info.displayName, startX, rowY, weaponStatusColor, HUD_TEXT_SCALE, screenCenterX, screenCenterY);

            int nameWidth = Math.round(mc.font.width(info.displayName) * HUD_TEXT_SCALE);
            int barCenterX = startX + nameWidth + textBarGap + barWidth / 2;
            int barCenterY = rowY + 1;
            int safeMaxCooldown = Math.max(1, info.maxCooldown);
            float targetProgress = Mth.clamp((float) Math.max(0, info.currentTick) / (float) safeMaxCooldown, 0f, 1f);
            float progress = smoothExp(data.smoothWeaponCooldownRatios.get(i), targetProgress, hudAlpha);
            data.smoothWeaponCooldownRatios.set(i, progress);
            float readyProgress = info.remainingCooldown ? 1.0f - progress : progress;

            drawHollowRectangle(poseStack, barCenterX, barCenterY, barWidth, barHeight + 2, 1, weaponStatusColor, screenCenterX, screenCenterY);

            int red = Mth.floor(Mth.lerp(readyProgress, 0xFF, 0x00));
            int green = Mth.floor(Mth.lerp(readyProgress, 0x33, 0xFF));
            int dynamicColor = FastColor.ARGB32.color(TEXT_ALPHA, red, green, 0x33);
            int fillWidth = Mth.floor((barWidth - 2) * progress);
            if (fillWidth > 0) {
                fillRectangle(poseStack, barCenterX - barWidth / 2 + 1, barCenterY - barHeight / 2 + 1, fillWidth, barHeight - 1, dynamicColor, screenCenterX, screenCenterY);
            }
        }
    }

    private static void drawWarpSwitch(PoseStack poseStack, MultiBufferSource.BufferSource buffers, ControlSeatClientData data, int x, int y, int screenCenterX, int screenCenterY) {
        boolean active = data.isWarpPreparing || data.hasPendingWarpTeleport;
        if (!active) {
            drawKeyedSwitch(poseStack, buffers, "Warp", vsieKeyMappings.KEY_START_WARP, x, y, false, false, MODE_BUTTON_WIDTH, MODE_BUTTON_HEIGHT, screenCenterX, screenCenterY);
            if (data.warpE710Insufficient) {
                drawCenteredText(poseStack, buffers, "NO E-710", x, y + 13, WARP_WARNING_COLOR, HUD_TEXT_SCALE, screenCenterX, screenCenterY);
            }
            return;
        }

        String label = data.hasPendingWarpTeleport ? "JUMP" : "ALIGN";
        drawCenteredText(poseStack, buffers, label, x, y, WARP_COLOR, HUD_TEXT_SCALE, screenCenterX, screenCenterY);
        drawHollowRectangle(poseStack, x, y + 2, MODE_BUTTON_WIDTH, MODE_BUTTON_HEIGHT, 1, WARP_COLOR, screenCenterX, screenCenterY);
    }

    private static void drawHyperRelaySwitch(PoseStack poseStack, MultiBufferSource.BufferSource buffers, int x, int y, int screenCenterX, int screenCenterY) {
        DeepSpaceHudBridge.HyperRelayStatus status = DeepSpaceHudBridge.hyperRelayStatus();
        int countdown = status.countdownTicks();
        if (countdown != 0) {
            int seconds = (countdown + 19) / 20;
            // Negative countdown acknowledges preparation while destination readiness is pending.
            String label = countdown < 0 ? "JUMP ..." : "JUMP " + seconds;
            drawCenteredText(poseStack, buffers, label, x, y, WARP_COLOR, HUD_TEXT_SCALE, screenCenterX, screenCenterY);
            drawHollowRectangle(poseStack, x, y + 2, MODE_BUTTON_WIDTH, MODE_BUTTON_HEIGHT, 1, WARP_COLOR, screenCenterX, screenCenterY);
        } else {
            drawKeyedSwitch(poseStack, buffers, "Hyper", vsieKeyMappings.KEY_ACTIVATE_HYPER_RELAY, x, y,
                    status.inRange(), false, MODE_BUTTON_WIDTH, MODE_BUTTON_HEIGHT, screenCenterX, screenCenterY);
        }
    }

    private static void drawSwitch(PoseStack poseStack, MultiBufferSource.BufferSource buffers, String label, int x, int y, boolean active, int width, int height, int screenCenterX, int screenCenterY) {
        int color = active ? MAIN_COLOR : SUB_COLOR;
        drawCenteredText(poseStack, buffers, label, x, y, color, HUD_TEXT_SCALE, screenCenterX, screenCenterY);
        drawHollowRectangle(poseStack, x, y + 2, width, height, 1, color, screenCenterX, screenCenterY);
    }

    private static void drawKeyedSwitch(PoseStack poseStack, MultiBufferSource.BufferSource buffers, String label, KeyMapping keyMapping, int x, int y, boolean active, boolean forcedDisabled, int width, int height, int screenCenterX, int screenCenterY) {
        int color = forcedDisabled ? ASSIST_LOCK_COLOR : (active ? MAIN_COLOR : SUB_COLOR);
        int keyColor = forcedDisabled ? ASSIST_LOCK_COLOR : KEY_COLOR;
        CachedKeyText cachedKeyText = getCachedKeyText(keyMapping);
        String keyText = cachedKeyText.text();
        String separator = keyText.isEmpty() ? "" : " ";
        int keyWidth = cachedKeyText.width();
        int totalWidth = keyWidth + mc.font.width(separator + label);
        // Reserve a label-free inset even for long rebound key names, so a coupling badge never covers the text.
        int scaledWidth=(int)Math.ceil(totalWidth*HUD_TEXT_SCALE);
        boolean hasCoupling=keyMapping==vsieKeyMappings.KEY_TOGGLE_FORCE_ASSIST || keyMapping==vsieKeyMappings.KEY_TOGGLE_TORQUE_ASSIST;
        width=Math.max(width,hasCoupling ? CouplingHudLayout.buttonWidth(scaledWidth) : scaledWidth+6);
        int leftX = hasCoupling ? CouplingHudLayout.labelLeft(x,width,scaledWidth) : x-scaledWidth/2;

        drawLeftText(poseStack, buffers, keyText, leftX, y, keyColor, HUD_TEXT_SCALE, screenCenterX, screenCenterY);
        drawLeftText(poseStack, buffers, separator + label, Math.round(leftX + keyWidth * HUD_TEXT_SCALE), y, color, HUD_TEXT_SCALE, screenCenterX, screenCenterY);
        drawHollowRectangle(poseStack, x, y + 2, width, height, 1, color, screenCenterX, screenCenterY);
    }

    private static int computeModeButtonWidth() {
        KeyMapping[] keys={vsieKeyMappings.KEY_TOGGLE_SHIELD,vsieKeyMappings.KEY_TOGGLE_FORCE_ASSIST,
                vsieKeyMappings.KEY_TOGGLE_TORQUE_ASSIST,vsieKeyMappings.KEY_TOGGLE_ANTI_GRAVITY,
                vsieKeyMappings.KEY_START_WARP,vsieKeyMappings.KEY_TOGGLE_AUTO_LEVEL,
                vsieKeyMappings.KEY_TOGGLE_DEEPSPACE_HUD,vsieKeyMappings.KEY_ACTIVATE_HYPER_RELAY};
        String[] labels={"Shield","Force","Torque","AntiG","Warp","Level","DeepSpace","Hyper"};
        int width=MODE_BUTTON_WIDTH;
        for (int i=0;i<keys.length;i++) {
            if (i>=6 && !DeepSpaceHudBridge.available()) continue;
            int text=(int)Math.ceil(mc.font.width(getCachedKeyText(keys[i]).text()+" "+labels[i])*HUD_TEXT_SCALE);
            width=Math.max(width,i==1 || i==2 ? CouplingHudLayout.buttonWidth(text) : text+6);
        }
        return (width+1)&~1;
    }

    private static void drawCouplingBadge(PoseStack poseStack,MultiBufferSource.BufferSource buffers,KeyMapping key,
                                          int x,int y,boolean active,int screenCenterX,int screenCenterY) {
        int size=CouplingHudLayout.BADGE_SIZE;
        int color=active ? COUPLING_COLOR : COUPLING_DIM_COLOR;
        fillRectangle(poseStack,x-size/2,y-size/2,size,size,0xE0182430,screenCenterX,screenCenterY);
        drawHollowRectangle(poseStack,x,y,size,size,1,color,screenCenterX,screenCenterY);
        CachedKeyText name=getCachedKeyText(key);
        // Keep even a rebound multi-character key name inside its square.
        float scale=Math.min(HUD_TEXT_SCALE,(size-2f)/Math.max(1,name.width()));
        drawCenteredText(poseStack,buffers,name.text(),x,y-Math.round(mc.font.lineHeight*scale/2),
                color,scale,screenCenterX,screenCenterY);
    }

    private static CachedKeyText getCachedKeyText(KeyMapping keyMapping) {
        String resolvedText = keyMapping.getTranslatedKeyMessage().getString();
        CachedKeyText cached = KEY_TEXT_CACHE.get(keyMapping);
        if (cached != null && cached.text().equals(resolvedText)) {
            return cached;
        }
        CachedKeyText updated = new CachedKeyText(resolvedText, mc.font.width(resolvedText));
        KEY_TEXT_CACHE.put(keyMapping, updated);
        return updated;
    }

    private static void drawCenteredText(PoseStack poseStack, MultiBufferSource.BufferSource buffers, String text, int screenX, int screenY, int color, float scale, int screenCenterX, int screenCenterY) {
        poseStack.pushPose();
        try {
            poseStack.scale(scale, scale, 1.0F);
            float inv = 1.0F / scale;
            float width = mc.font.width(text);
            float localX = ((screenX - screenCenterX) - (width * scale) / 2.0f) * inv;
            float localY = (screenY - screenCenterY) * inv;
            Matrix4f matrix = poseStack.last().pose();
            drawText(buffers, text, localX, localY, color, matrix);
        } finally {
            poseStack.popPose();
        }
    }

    private static void drawLeftText(PoseStack poseStack, MultiBufferSource.BufferSource buffers, String text, int screenX, int screenY, int color, float scale, int screenCenterX, int screenCenterY) {
        poseStack.pushPose();
        try {
            poseStack.scale(scale, scale, 1.0F);
            float inv = 1.0F / scale;
            float localX = (screenX - screenCenterX) * inv;
            float localY = (screenY - screenCenterY) * inv;
            Matrix4f matrix = poseStack.last().pose();
            drawText(buffers, text, localX, localY, color, matrix);
        } finally {
            poseStack.popPose();
        }
    }

    private static void drawRightText(PoseStack poseStack, MultiBufferSource.BufferSource buffers, String text, int screenX, int screenY, int color, int screenCenterX, int screenCenterY) {
        int scaledWidth = Math.round(mc.font.width(text) * HUD_TEXT_SCALE);
        drawLeftText(poseStack, buffers, text, screenX - scaledWidth, screenY, color, HUD_TEXT_SCALE, screenCenterX, screenCenterY);
    }

    private static void drawText(MultiBufferSource.BufferSource buffers, String text, float x, float y, int color, Matrix4f matrix) {
        if (hudTextCount==HUD_TEXT_COMMANDS.size()) HUD_TEXT_COMMANDS.add(new HudTextCommand());
        HudTextCommand command=HUD_TEXT_COMMANDS.get(hudTextCount++);
        command.text=text; command.x=x; command.y=y; command.color=color;
        command.matrix.set(matrix);
    }

    private static void drawThickLine(PoseStack poseStack, int screenX1, int screenY1, int screenX2, int screenY2, int thickness, int argb, int screenCenterX, int screenCenterY) {
        if (thickness <= 0) {
            return;
        }

        int x1 = screenX1 - screenCenterX;
        int y1 = screenY1 - screenCenterY;
        int x2 = screenX2 - screenCenterX;
        int y2 = screenY2 - screenCenterY;
        if (x1 == x2 && y1 == y2) {
            return;
        }

        // Emit a standalone quad; unlike strips, independent widgets cannot join into stray triangles.
        float dx=x2-x1,dy=y2-y1,length=(float)Math.sqrt(dx*dx+dy*dy);
        float nx=dy/length*thickness*.5f,ny=-dx/length*thickness*.5f;
        emitHudQuad(poseStack.last().pose(),x1+nx,y1+ny,x1-nx,y1-ny,x2-nx,y2-ny,x2+nx,y2+ny,argb);
    }

    private static void drawHollowRectangle(PoseStack poseStack, int screenCenterRectX, int screenCenterRectY, int width, int height, int thickness, int argb, int screenCenterX, int screenCenterY) {
        if (width <= 0 || height <= 0 || thickness <= 0) {
            return;
        }

        float x=screenCenterRectX-screenCenterX,y=screenCenterRectY-screenCenterY;
        float l=x-width*.5f,r=x+width*.5f,t=y-height*.5f,b=y+height*.5f;
        float inset=Math.min(thickness,Math.min(width,height)*.5f);
        Matrix4f matrix=poseStack.last().pose();
        emitHudQuad(matrix,l,t,r,t,r,t+inset,l,t+inset,argb);
        emitHudQuad(matrix,l,b-inset,r,b-inset,r,b,l,b,argb);
        emitHudQuad(matrix,l,t+inset,l+inset,t+inset,l+inset,b-inset,l,b-inset,argb);
        emitHudQuad(matrix,r-inset,t+inset,r,t+inset,r,b-inset,r-inset,b-inset,argb);
    }

    private static void drawPartialArc(PoseStack poseStack, int localCenterX, int localCenterY, int radius, int thickness, int argb, float startAngleDeg, float endAngleDeg) {
        if (radius <= 0 || thickness <= 0 || Math.abs(endAngleDeg - startAngleDeg) < 0.0001F) {
            return;
        }

        double start=Math.toRadians(startAngleDeg),end=Math.toRadians(endAngleDeg);
        if (end<start) end+=Math.PI*2;
        if (hudEdgeFeather>0) {
            // Keep all smooth arc bands in the panel's existing geometry batch.
            HudAntialiasing.arc(hudGeometry,poseStack.last().pose(),localCenterX,localCenterY,
                    radius,thickness,start,end,hudEdgeFeather,argb);
            return;
        }
        // Roughly two GUI pixels per chord preserves the silhouette without hundreds of subpixel segments per arc.
        int segments=Math.max(16,(int)Math.ceil((end-start)*radius/2));
        float inner=Math.max(0,radius-thickness);
        Matrix4f matrix=poseStack.last().pose();
        float oldCos=(float)Math.cos(start),oldSin=(float)Math.sin(start);
        for (int i=1;i<=segments;i++) {
            double angle=start+(end-start)*i/segments;
            float cos=(float)Math.cos(angle),sin=(float)Math.sin(angle);
            emitHudQuad(matrix,localCenterX+oldCos*radius,localCenterY+oldSin*radius,
                    localCenterX+oldCos*inner,localCenterY+oldSin*inner,
                    localCenterX+cos*inner,localCenterY+sin*inner,
                    localCenterX+cos*radius,localCenterY+sin*radius,argb);
            oldCos=cos; oldSin=sin;
        }
    }

    private static void fillRectangle(PoseStack poseStack, int screenLeft, int screenTop, int width, int height, int argb, int screenCenterX, int screenCenterY) {
        if (width <= 0 || height <= 0) {
            return;
        }

        int left = screenLeft - screenCenterX;
        int top = screenTop - screenCenterY;
        int right = left + width;
        int bottom = top + height;

        emitHudQuad(poseStack.last().pose(),left,top,left,bottom,right,bottom,right,top,argb);
    }

    private static void emitHudQuad(Matrix4f matrix,float x0,float y0,float x1,float y1,
                                     float x2,float y2,float x3,float y3,int color) {
        hudGeometry.addVertex(matrix,x0,y0,0).setColor(color);
        hudGeometry.addVertex(matrix,x1,y1,0).setColor(color);
        hudGeometry.addVertex(matrix,x2,y2,0).setColor(color);
        hudGeometry.addVertex(matrix,x3,y3,0).setColor(color);
    }

    private static void beginHudRender() {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        // Function: control-seat HUD is a pilot overlay and must stay visible through level geometry.
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
    }

    private static void endHudRender() {
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static float ratio(int available, int total) {
        if (total <= 0) {
            return 0f;
        }
        return Mth.clamp((float) available / (float) total, 0f, 1f);
    }

    private static float computeFrameDeltaSeconds() {
        long now = System.nanoTime();
        if (lastHudRenderTimeNanos < 0L) {
            lastHudRenderTimeNanos = now;
            return 1f / 60f;
        }
        long deltaNanos = now - lastHudRenderTimeNanos;
        lastHudRenderTimeNanos = now;
        return Mth.clamp(deltaNanos / 1_000_000_000f, 1f / 240f, 1f / 15f);
    }

    private static float computeSmoothingAlpha(float deltaSeconds, float responsePerSecond) {
        return Mth.clamp(1f - (float) Math.exp(-responsePerSecond * deltaSeconds), 0f, 1f);
    }

    private static float smoothExp(float current, float target, float alpha) {
        return Mth.lerp(alpha, current, target);
    }

    private static int computeVisualThrottle(ControlSeatClientData data) {
        int targetThrottle = Mth.clamp(data.throttle, -100, 100);
        if (Math.abs(targetThrottle) == 100) {
            // Function: exponential smoothing approaches endpoints asymptotically, so snap the HUD at real full throttle.
            return targetThrottle;
        }
        return Mth.clamp(Math.round(Mth.lerp(data.smoothThrottle, -100f, 100f)), -99, 99);
    }

    private static String formatSpeedText(double shipSpeed) {
        return "SPD " + formatFixed(shipSpeed, 1);
    }

    private static String formatCoordinatesText(Vector3d coordinates) {
        return "XYZ " + Math.round(coordinates.x) + " " + Math.round(coordinates.y) + " " + Math.round(coordinates.z);
    }

    private static String formatGForceText(double seatGForce) {
        return "G " + formatFixed(seatGForce, 2);
    }

    private static String formatFixed(double value, int decimals) {
        double clampedValue = Double.isFinite(value) ? value : 0.0D;
        long scale = decimals == 1 ? 10L : 100L;
        long rounded = Math.round(clampedValue * scale);
        boolean negative = rounded < 0;
        long abs = Math.abs(rounded);
        long whole = abs / scale;
        long fraction = abs % scale;
        String fractionText = decimals == 1
                ? Long.toString(fraction)
                : (fraction < 10 ? "0" + fraction : Long.toString(fraction));
        return (negative ? "-" : "") + whole + "." + fractionText;
    }

    private static String formatSignedAngle(long angle) {
        long clamped = Math.max(-99L, Math.min(99L, angle));
        String digits = Math.abs(clamped) < 10 ? "0" + Math.abs(clamped) : Long.toString(Math.abs(clamped));
        return (clamped >= 0 ? "+" : "-") + digits;
    }

    private static boolean isCardinal(double angle) {
        double[] cardinals = {0, 90, 180, 270};
        for (double cardinal : cardinals) {
            double delta = Math.abs(angle - cardinal);
            delta = Math.min(delta, 360 - delta);
            if (delta < 0.5) {
                return true;
            }
        }
        return false;
    }

    private static int lerpColor(int color1, int color2, float t) {
        t = Math.max(0.0f, Math.min(1.0f, t));

        int a1 = (color1 >> 24) & 0xFF;
        int r1 = (color1 >> 16) & 0xFF;
        int g1 = (color1 >> 8) & 0xFF;
        int b1 = color1 & 0xFF;
        int a2 = (color2 >> 24) & 0xFF;
        int r2 = (color2 >> 16) & 0xFF;
        int g2 = (color2 >> 8) & 0xFF;
        int b2 = color2 & 0xFF;

        int a = (int) (a1 + t * (a2 - a1));
        int r = (int) (r1 + t * (r2 - r1));
        int g = (int) (g1 + t * (g2 - g1));
        int b = (int) (b1 + t * (b2 - b1));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private record CachedKeyText(String text, int width) {
    }
}
