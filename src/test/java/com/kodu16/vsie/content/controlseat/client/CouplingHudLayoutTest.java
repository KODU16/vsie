package com.kodu16.vsie.content.controlseat.client;

import com.kodu16.vsie.content.controlseat.client.HUD.CouplingHudLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Pixel-level layout checks, including long rebound key names and negative throttle percentages. */
class CouplingHudLayoutTest {
    @Test void upperLeftBadgeNeverCoversGreenKeyOrFunctionText() {
        for (int textWidth=1;textWidth<=220;textWidth++) {
            int width=CouplingHudLayout.buttonWidth(textWidth);
            int left=CouplingHudLayout.labelLeft(100,width,textWidth);
            int badgeRight=CouplingHudLayout.badgeX(100,width)+CouplingHudLayout.BADGE_SIZE/2;
            assertTrue(left>=badgeRight+4);
            assertTrue(left+textWidth<=100+width/2-2);
            int neighborCenter=100+width+18;
            assertTrue(CouplingHudLayout.badgeX(neighborCenter,width)-CouplingHudLayout.BADGE_SIZE/2>100+width/2);
        }
    }

    @Test void throttleBadgeStaysEntirelyLeftOfPercentageText() {
        for (int width : new int[]{8,12,18,25,60}) {
            int center=CouplingHudLayout.throttleBadgeX(100,width);
            assertEquals(4,100-width-(center+CouplingHudLayout.BADGE_SIZE/2));
        }
    }

    @Test void badgeContainsOnlyTheBoundKeyNameAndUsesTheSamePaleBlueForBorderAndText() throws Exception {
        String hud=Files.readString(Path.of("src/main/java/com/kodu16/vsie/content/controlseat/client/HUD/ControlSeatWorldHudRenderer.java"));
        String badge=hud.substring(hud.indexOf("private static void drawCouplingBadge"),hud.indexOf("private static CachedKeyText getCachedKeyText"));
        assertTrue(badge.contains("name.text()"));
        assertTrue(badge.contains("active ? COUPLING_COLOR : COUPLING_DIM_COLOR"));
        assertTrue(badge.contains("color,scale"));
        assertTrue(badge.contains("1,color"));
        assertFalse(badge.contains("+label"));
        assertFalse(badge.contains("Coupling\""));
    }

    @Test void modesAreSynchronizedSavedAndToggleEdgesAreSeparateFromHeldAssistInputs() throws Exception {
        Path root=Path.of("src/main/java/com/kodu16/vsie");
        String input=Files.readString(root.resolve("content/controlseat/client/Input/ClientSeatInputSender.java"));
        assertTrue(input.contains("consumeCouplingToggle(vsieKeyMappings.KEY_COUPLE_THROTTLE"));
        assertTrue(input.contains("return clicked && !wasDown"));
        assertTrue(input.contains("KEY_TOGGLE_FORCE_ASSIST.isDown()"));
        String seat=Files.readString(root.resolve("content/controlseat/block/ControlSeatBlockEntity.java"));
        assertTrue(seat.contains("tag.putInt(\"CouplingModes\", controlseatData.coupling.modes())"));
        // The standard seat now dispatches through the shared pilot-control hook.
        assertTrue(seat.contains("tickPilotControls(level.getGameTime())"));
        String pilot=Files.readString(root.resolve("content/controlseat/AbstractControlSeatBlockEntity.java"));
        assertTrue(pilot.contains("tickPilotControls(long tick) { controlseatData.tickCoupling(tick); }"));
        String status=Files.readString(root.resolve("network/controlseat/S2C/ControlSeatStatusS2CPacket.java"));
        assertTrue(status.contains("buf.writeVarInt(couplingModes)"));
        assertTrue(status.contains("int couplingModes = buf.readVarInt()"));
        assertTrue(status.contains("clientData.couplingModes = pkt.couplingModes"));
        String keys=Files.readString(root.resolve("registries/vsieKeyMappings.java"));
        assertTrue(keys.contains("GLFW.GLFW_KEY_U"));
        assertTrue(keys.contains("GLFW.GLFW_KEY_I"));
        assertTrue(keys.contains("GLFW.GLFW_KEY_O"));
    }
}
