package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Питома водовіддача: діапазони Johnson (1967), оцінка з даних, переведення GWSA в рівень. */
class SpecificYieldTest {

    /** Johnson (1967), USGS WSP 1662-D, с. D1 (підсумкова таблиця): середнє, мінімум і максимум, %. */
    @Test
    void johnsonTableValues() {
        assertEquals(0.21, SpecificYield.Material.FINE_SAND.average(), 0.0);
        assertEquals(0.10, SpecificYield.Material.FINE_SAND.minimum(), 0.0);
        assertEquals(0.28, SpecificYield.Material.FINE_SAND.maximum(), 0.0);
        assertEquals(0.02, SpecificYield.Material.CLAY.average(), 0.0);
        assertEquals(0.08, SpecificYield.Material.SILT.average(), 0.0);
        assertEquals(10, SpecificYield.Material.values().length);
    }

    @Test
    void lithologyMapsToRangeOfMaterials() {
        SpecificYield.Range sands = SpecificYield.literature("Sands").orElseThrow();
        assertEquals(0.10, sands.minimum(), 0.0);          // найменше серед дрібного, середнього, грубого піску
        assertEquals(0.35, sands.maximum(), 0.0);
        assertEquals((0.21 + 0.26 + 0.27) / 3, sands.central(), 1e-12);
        assertEquals(sands, SpecificYield.literature("Sandstones and sands").orElseThrow(),
                "слабозцементовані пісковики й піски — як піски");
        assertEquals(0.08, SpecificYield.literature("Silts").orElseThrow().central(), 0.0);
        Optional<SpecificYield.Range> lime = SpecificYield.literature("Limestones and marls");
        assertTrue(lime.isEmpty(), "для вапняків у таблиці Johnson значень немає");
    }

    /** GWSA = Sy·ΔH·1000 (мм) з шумом → оцінка Sy через МНК без вільного члена відновлює Sy. */
    @Test
    void fittedSpecificYieldRecoversSyntheticValue() {
        Random rnd = new Random(7);
        int n = 200;
        List<YearMonth> m = new ArrayList<>();
        double[] dh = new double[n];
        double[] gwsa = new double[n];
        double sy = 0.12;
        for (int k = 0; k < n; k++) {
            m.add(YearMonth.of(2002, 4).plusMonths(k));
            dh[k] = 0.6 * Math.sin(2 * Math.PI * k / 12.0) - 0.004 * k + 0.05 * rnd.nextGaussian();
            gwsa[k] = sy * dh[k] * HydroConstants.M_TO_MM + 2.0 * rnd.nextGaussian();
        }
        dh[10] = Double.NaN;
        assertEquals(sy, SpecificYield.fit(gwsa, dh), 0.005);
        // Оцінка за відношенням річних амплітуд (сезонний хід) теж близька.
        assertEquals(sy, SpecificYield.fitAnnualAmplitude(m, gwsa, dh), 0.01);
    }

    @Test
    void headFromStorage() {
        double[] h = SpecificYield.toHead(new double[] {50.0, Double.NaN}, 0.25);
        assertEquals(0.2, h[0], 1e-12, "50 мм води при Sy = 0,25 — 0,2 м рівня");
        assertTrue(Double.isNaN(h[1]));
    }
}
