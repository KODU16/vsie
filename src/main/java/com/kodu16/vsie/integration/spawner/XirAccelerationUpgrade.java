package com.kodu16.vsie.integration.spawner;

import java.util.Map;

/** One-time upgrade for existing stock XIR cores; later GUI edits keep their authored values. */
public final class XirAccelerationUpgrade {
    private static final Map<String, Double> PREVIOUS = Map.of(
            "ebl_xir_f_deepspace", 55d, "ebl_xir_m_deepspace", 55d,
            "ebl_xir_n_deepspace", 60d, "ebl_xir_t_deepspace", 120d,
            "ebl_xir_p_deepspace", 34d, "ebl_xir_h_deepspace", 20d);
    private XirAccelerationUpgrade() { }
    public static boolean managed(String pack) { return PREVIOUS.containsKey(pack); }
    public static double value(String pack, double saved, int revision) {
        Double previous = PREVIOUS.get(pack);
        return revision < 1 && previous != null && saved == previous ? saved * 5 : saved;
    }
}
