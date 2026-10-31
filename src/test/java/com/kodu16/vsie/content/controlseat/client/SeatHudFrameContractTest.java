package com.kodu16.vsie.content.controlseat.client;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Production contracts for unlocked seat anchoring; the locked pilot now explicitly uses a screen-space panel. */
class SeatHudFrameContractTest {
    private String renderer() throws Exception {
        return Files.readString(Path.of("src/main/java/com/kodu16/vsie/content/controlseat/client/HUD/ControlSeatWorldHudRenderer.java"));
    }

    @Test void unlockedWorldHudUsesTheSeatAnchorAndOneCameraFrameSnapshot() throws Exception {
        String source=renderer();
        assertFalse(source.contains("usesStableFirstPersonTranslation"));
        assertFalse(source.contains("hudTranslation = hudForward.scale"));
        assertTrue(source.contains("captureCameraFrame"));
        assertTrue(source.contains("renderPose().bakeIntoMatrix"));
        assertTrue(source.contains("ControlSeatHudTransform.cameraRelative"));
        assertTrue(source.contains("if (usesLockedScreenHud(player,data)) return;"));
    }

    @Test void localSeatAnchorIsNotReplacedWithPlayerEyeOrCameraForward() throws Exception {
        String source=renderer();
        assertTrue(source.contains("ControlSeatMountEntity.getSeatMountPosition"));
        assertTrue(source.contains("HUD_EYE_HEIGHT_FROM_MOUNT"));
        assertFalse(source.contains("player.getEyePosition()"));
        assertFalse(source.contains("getLookVector()"));
        assertFalse(source.contains("cameraOrientation()"));
        assertTrue(source.contains("cameraFrame"));
    }

    @Test void frameIsCapturedAtCompletedCameraSetupAndInvalidatedAcrossSeatsOrLevels() throws Exception {
        String mixin=Files.readString(Path.of("src/main/java/com/kodu16/vsie/mixin/ControlSeatHudCameraMixin.java"));
        assertTrue(mixin.contains("method=\"setup\",at=@At(\"TAIL\")"));
        assertTrue(mixin.contains("ControlSeatWorldHudRenderer.captureCameraFrame"));
        assertFalse(mixin.contains(".setPosition("));
        assertFalse(mixin.contains(".setRotation("));
        String source=renderer();
        assertTrue(source.contains("frame.level()!=mc.level"));
        assertTrue(source.contains("frame.camera()!=event.getCamera()"));
        assertTrue(source.contains("!frame.seatPos().equals(controlSeatPos)"));
        assertTrue(Files.readString(Path.of("src/main/resources/vsie.mixins.json")).contains("ControlSeatHudCameraMixin"));
    }
}
