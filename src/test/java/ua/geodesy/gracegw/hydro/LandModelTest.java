package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Складники запасів води моделей суші: SM, SWE, CWS і TWS з полів файлів, мм. */
class LandModelTest {

    /** Поля 1 × 2 зі сталими значеннями для кожної змінної моделі. */
    private static Map<String, double[][]> fields(LandModel m, Map<String, Double> v) {
        Map<String, double[][]> f = new HashMap<>();
        for (String name : m.variables()) {
            double x = v.getOrDefault(name, 0.0);
            f.put(name, new double[][] {{x, x}});
        }
        return f;
    }

    @Test
    void noahSumsFourLayers() {
        LandModel.Components c = LandModel.NOAH.combine(fields(LandModel.NOAH, Map.of(
                "SoilMoi0_10cm_inst", 30.0, "SoilMoi10_40cm_inst", 80.0, "SoilMoi40_100cm_inst", 150.0,
                "SoilMoi100_200cm_inst", 240.0, "SWE_inst", 12.0, "CanopInt_inst", 0.3)));
        assertEquals(500.0, c.sm()[0][0], 1e-12);
        assertEquals(12.0, c.swe()[0][1], 1e-12);
        assertEquals(0.3, c.cws()[0][0], 1e-12);
        assertEquals(512.3, c.tws()[0][0], 1e-12);
    }

    @Test
    void clsmUsesRootZoneAndModelTws() {
        // GLDAS-2 README, розд. 3.5, п. 4: TWS CLSM включає ґрунтові води; GWS = TWS − RZ − SWE − CanopInt.
        LandModel.Components c = LandModel.CLSM.combine(fields(LandModel.CLSM, Map.of(
                "SoilMoist_RZ_inst", 300.0, "SWE_inst", 5.0, "CanopInt_inst", 0.2, "TWS_inst", 905.2)));
        assertEquals(300.0, c.sm()[0][0], 1e-12);
        assertEquals(905.2, c.tws()[0][0], 1e-12);
        assertEquals(600.0, c.tws()[0][0] - c.sm()[0][0] - c.swe()[0][0] - c.cws()[0][0], 1e-9);
        assertTrue(LandModel.CLSM.variables().contains("TWS_inst"));
    }

    @Test
    void vicSumsThreeLayers() {
        LandModel.Components c = LandModel.VIC.combine(fields(LandModel.VIC, Map.of(
                "SoilMoi0_30cm_inst", 20.0, "SoilMoi_depth2_inst", 200.0, "SoilMoi_depth3_inst", 300.0)));
        assertEquals(520.0, c.sm()[0][0], 1e-12);
        assertEquals(520.0, c.tws()[0][0], 1e-12);
    }

    @Test
    void era5LandConvertsVolumetricMoistureAndMetres() {
        // θ = 0,3 у шарах 7, 21, 72 і 189 см: 0,3 · 2,89 м · 1000 = 867 мм; сніг і skin reservoir — м в. е.
        LandModel.Components c = LandModel.ERA5LAND.combine(fields(LandModel.ERA5LAND, Map.of(
                "swvl1", 0.3, "swvl2", 0.3, "swvl3", 0.3, "swvl4", 0.3, "sd", 0.05, "src", 0.0004)));
        assertEquals(867.0, c.sm()[0][0], 1e-9);
        assertEquals(50.0, c.swe()[0][0], 1e-12);
        assertEquals(0.4, c.cws()[0][0], 1e-12);
        assertEquals(917.4, c.tws()[0][0], 1e-9);
        assertEquals(List.of("swvl1", "swvl2", "swvl3", "swvl4", "sd", "src"), LandModel.ERA5LAND.variables());
    }

    @Test
    void topMetreSumsLayersDownToOneMetre() {
        // Noah: 0–10, 10–40, 40–100 см; шар 100–200 см у товщу 0–1 м не входить.
        LandModel.Components n = LandModel.NOAH.combine(fields(LandModel.NOAH, Map.of(
                "SoilMoi0_10cm_inst", 30.0, "SoilMoi10_40cm_inst", 80.0, "SoilMoi40_100cm_inst", 150.0,
                "SoilMoi100_200cm_inst", 240.0)));
        assertEquals(260.0, n.smTop()[0][0], 1e-12);
        // ERA5-Land: шари 0–7, 7–28, 28–100 см (θ = 0,3 · 1 м · 1000 = 300 мм).
        LandModel.Components e = LandModel.ERA5LAND.combine(fields(LandModel.ERA5LAND, Map.of(
                "swvl1", 0.3, "swvl2", 0.3, "swvl3", 0.3, "swvl4", 0.3)));
        assertEquals(300.0, e.smTop()[0][1], 1e-9);
        // CLSM: волога кореневої зони 0–100 см — уся SM моделі.
        LandModel.Components c = LandModel.CLSM.combine(fields(LandModel.CLSM, Map.of("SoilMoist_RZ_inst", 300.0)));
        assertEquals(300.0, c.smTop()[0][0], 1e-12);
    }

    @Test
    void vicHasNoTopMetre() {
        // Шар 2 VIC має змінну товщину: межі 1 м у моделі немає.
        LandModel.Components v = LandModel.VIC.combine(fields(LandModel.VIC, Map.of("SoilMoi0_30cm_inst", 20.0)));
        assertTrue(Double.isNaN(v.smTop()[0][0]));
        assertTrue(!LandModel.VIC.hasTopMetre() && LandModel.NOAH.hasTopMetre());
    }

    @Test
    void fourComponentConstructorLeavesTopMetreEmpty() {
        double[][] f = {{1.0, 2.0}};
        LandModel.Components c = new LandModel.Components(f, f, f, f);
        assertTrue(Double.isNaN(c.smTop()[0][0]) && Double.isNaN(c.smTop()[0][1]));
    }

    @Test
    void missingValuesPropagate() {
        Map<String, double[][]> f = fields(LandModel.NOAH, Map.of());
        f.get("SWE_inst")[0][1] = Double.NaN;
        LandModel.Components c = LandModel.NOAH.combine(f);
        assertTrue(Double.isNaN(c.tws()[0][1]));
        assertEquals(0.0, c.tws()[0][0]);
    }

    @Test
    void missingVariableIsAnError() {
        Map<String, double[][]> f = fields(LandModel.NOAH, Map.of());
        f.remove("CanopInt_inst");
        assertThrows(IllegalArgumentException.class, () -> LandModel.NOAH.combine(f));
    }
}
