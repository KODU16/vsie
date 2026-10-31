package com.kodu16.vsie.content.controlseat.client;

import com.kodu16.vsie.content.controlseat.client.HUD.CouplingHudLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Regressions for the revised locked-screen/unlocked-world HUD and tightly aligned coupling badges. */
class SeatHudDisplayModeTest {
    private String renderer() throws Exception {
        return Files.readString(Path.of("src/main/java/com/kodu16/vsie/content/controlseat/client/HUD/ControlSeatWorldHudRenderer.java"));
    }

    @Test void badgeSharesTheGreenControlsHeightAndLeftBorderWithoutOversizedPadding() {
        assertEquals(10,CouplingHudLayout.BADGE_SIZE);
        assertTrue(CouplingHudLayout.MIN_BUTTON_WIDTH<=44);
        for (int text=10;text<=100;text++) {
            int width=CouplingHudLayout.buttonWidth(text);
            assertEquals(0,width%2);
            assertEquals(100-width/2,CouplingHudLayout.badgeX(100,width)-CouplingHudLayout.BADGE_SIZE/2);
            assertTrue(width<=Math.max(44,text+17));
        }
    }

    @Test void lockedScreenModeIsExclusiveAndDoesNotReadShipOrCameraCoordinates() throws Exception {
        String source=renderer();
        int gui=source.indexOf("public static void onRenderLockedHud");
        assertTrue(gui>=0);
        String screen=source.substring(gui,source.indexOf("private static boolean usesLockedScreenHud",gui));
        assertTrue(screen.contains("VanillaGuiLayers.HOTBAR"));
        assertTrue(screen.contains("usesLockedScreenHud(player,data)"));
        assertFalse(screen.contains("cameraFrame"));
        assertFalse(screen.contains("getCamera()"));
        assertFalse(screen.contains("renderPose()"));
        assertTrue(source.contains("if (usesLockedScreenHud(player,data)) return;"));
    }

    @Test void bothModesShareBoundedReusableBuffersAndOneGeometryUpload() throws Exception {
        String source=renderer();
        assertTrue(source.contains("HUD_GEOMETRY_MEMORY"));
        assertTrue(source.contains("HUD_TEXT_BUFFERS"));
        assertFalse(source.contains("Tesselator.getInstance()"));
        assertEquals(1,source.split("BufferUploader.drawWithShader",-1).length-1);
        assertTrue(source.contains("drawBufferedPanel"));
        // Mixed Chinese/Latin font atlases must still render text after every background quad.
        assertTrue(source.indexOf("BufferUploader.drawWithShader")<source.indexOf("mc.font.drawInBatch(command.text"));
        assertTrue(source.contains("HUD_TEXT_COMMANDS.get(i).text=null"));
    }

    @Test void couplingBadgesAreAlwaysDrawnAndThrottleUsesAConstantReservedNumberWidth() throws Exception {
        String source=renderer();
        assertTrue(source.contains("COUPLING_DIM_COLOR"));
        assertTrue(source.contains("mc.font.width(\"-100%\")"));
        assertFalse(source.contains("mc.font.width(visualThrottle+\"%\")"));
        assertTrue(source.contains("switchY+2"));
        assertFalse(source.contains("switchY-4"));
    }
}
