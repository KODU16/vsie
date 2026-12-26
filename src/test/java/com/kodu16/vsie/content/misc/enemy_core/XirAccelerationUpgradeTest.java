package com.kodu16.vsie.content.misc.enemy_core;

import com.kodu16.vsie.integration.spawner.XirAccelerationUpgrade;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Existing fleet upgrades once, and pre-upgraded blueprints and later manual settings do not multiply again. */
class XirAccelerationUpgradeTest {
    @Test void sixStockProfilesUpgradeToFivefoldValuesExactlyOnce() {
        String[] names = {"f", "m", "n", "t", "p", "h"};
        double[] previous = {55, 55, 60, 120, 34, 20};
        for (int i = 0; i < names.length; i++) {
            String pack = "ebl_xir_" + names[i] + "_deepspace";
            double next = XirAccelerationUpgrade.value(pack, previous[i], 0);
            assertEquals(previous[i] * 5, next);
            assertEquals(next, XirAccelerationUpgrade.value(pack, next, 0));
            assertEquals(next, XirAccelerationUpgrade.value(pack, next, 1));
        }
    }
    @Test void laterGuiValuesAndCustomUnmanagedShipsArePreserved() {
        assertEquals(55, XirAccelerationUpgrade.value("ebl_xir_f_deepspace", 55, 1));
        assertEquals(77, XirAccelerationUpgrade.value("ebl_xir_f_deepspace", 77, 0));
        assertEquals(55, XirAccelerationUpgrade.value("custom_pack", 55, 0));
    }
}
