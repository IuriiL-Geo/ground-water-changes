package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Аномалія запасів підземних вод ΔGWS = k·ΔTWS − ΔSM − ΔSWE − ΔCWS і ансамбль варіантів. */
class GwsaTest {

    @Test
    void scalesTwsaAndSubtractsModelStorages() {
        double[] g = Gwsa.compute(new double[] {10, -20, 30}, 1.1, new double[] {2, -5, 4},
                new double[] {1, 0, 0}, new double[] {0.5, 0, -0.5});
        assertArrayEquals(new double[] {11 - 3.5, -22 + 5, 33 - 3.5}, g, 1e-12);
    }

    @Test
    void missingMonthsGiveNan() {
        double[] g = Gwsa.compute(new double[] {10, Double.NaN}, 1.0, new double[] {1, 1}, new double[] {Double.NaN, 0},
                new double[] {0, 0});
        assertTrue(Double.isNaN(g[0]));
        assertTrue(Double.isNaN(g[1]));
    }

    @Test
    void ensembleMeanSpreadAndRange() {
        Gwsa.Ensemble e = Gwsa.ensemble(List.of(new double[] {1, 10, Double.NaN}, new double[] {3, 10, 5},
                new double[] {5, 10, 7}));
        assertArrayEquals(new double[] {3, 10, 6}, e.mean(), 1e-12);
        // Стандартне відхилення членів ансамблю (n − 1): для {1, 3, 5} — 2, для {5, 7} — √2.
        assertArrayEquals(new double[] {2, 0, Math.sqrt(2)}, e.spread(), 1e-12);
        assertArrayEquals(new double[] {1, 10, 5}, e.min(), 1e-12);
        assertArrayEquals(new double[] {5, 10, 7}, e.max(), 1e-12);
        assertArrayEquals(new int[] {3, 3, 2}, e.count());
    }

    @Test
    void ensembleOfNothingIsNan() {
        Gwsa.Ensemble e = Gwsa.ensemble(List.of(new double[] {Double.NaN}, new double[] {Double.NaN}));
        assertTrue(Double.isNaN(e.mean()[0]));
        assertTrue(Double.isNaN(e.spread()[0]));
        assertEquals(0, e.count()[0]);
    }

    @Test
    void lengthsMustAgree() {
        assertThrows(IllegalArgumentException.class, () -> Gwsa.compute(new double[2], 1, new double[3], new double[2],
                new double[2]));
        assertThrows(IllegalArgumentException.class, () -> Gwsa.ensemble(List.of(new double[2], new double[3])));
        assertThrows(IllegalArgumentException.class, () -> Gwsa.ensemble(List.of()));
    }

    @Test
    void surfaceWaterIsRemovedBeforeGain() {
        double[] twsa = {10, -20, 30};
        double[] sm = {1, 2, 3};
        double[] swe = {0, 1, 0};
        double[] cws = {0.5, 0.5, 0.5};
        double[] sws = {4, -8, Double.NaN};
        // ΔGWS = k·(ΔTWS − ΔSWS_f) − ΔSM − ΔSWE − ΔCWS
        double[] g = Gwsa.compute(twsa, 1.5, sm, swe, cws, sws);
        assertEquals(1.5 * (10 - 4) - 1 - 0 - 0.5, g[0], 1e-12);
        assertEquals(1.5 * (-20 + 8) - 2 - 1 - 0.5, g[1], 1e-12);
        assertTrue(Double.isNaN(g[2]));
        // Без поверхневих вод — та сама формула, що й раніше.
        double[] zero = new double[3];
        assertArrayEquals(Gwsa.compute(twsa, 1.5, sm, swe, cws),
                Gwsa.compute(twsa, 1.5, sm, swe, cws, zero), 0.0);
        assertThrows(IllegalArgumentException.class, () -> Gwsa.compute(twsa, 1.5, sm, swe, cws, new double[2]));
    }
}
