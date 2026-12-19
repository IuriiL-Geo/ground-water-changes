package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Бюджет похибок тренду: сума складників у квадратурі, частки, значущість. */
class TrendBudgetTest {

    @Test
    void componentsAddInQuadrature() {
        Map<TrendBudget.Component, Double> c = new EnumMap<>(TrendBudget.Component.class);
        c.put(TrendBudget.Component.STATISTICAL, 3.0);
        c.put(TrendBudget.Component.LAND_MODELS, 4.0);
        TrendBudget b = new TrendBudget(-9.9, c);
        assertEquals(5.0, b.total(), 1e-12);
        assertEquals(9.0 / 25.0, b.share(TrendBudget.Component.STATISTICAL), 1e-12);
        assertEquals(0.0, b.sigma(TrendBudget.Component.GIA), 0.0);
        assertEquals(0.0, b.share(TrendBudget.Component.GIA), 0.0);
    }

    @Test
    void significanceUsesTwoSidedNinetyFivePercent() {
        Map<TrendBudget.Component, Double> c = new EnumMap<>(TrendBudget.Component.class);
        c.put(TrendBudget.Component.STATISTICAL, 5.0);
        assertTrue(new TrendBudget(-9.9, c).significant());
        assertFalse(new TrendBudget(-9.7, c).significant());
        assertEquals(1.96 * 5.0, new TrendBudget(-9.9, c).halfWidth95(), 1e-12);
    }

    @Test
    void negativeOrNonFiniteSigmaIsRejected() {
        Map<TrendBudget.Component, Double> c = new EnumMap<>(TrendBudget.Component.class);
        c.put(TrendBudget.Component.GAIN, -1.0);
        assertThrows(IllegalArgumentException.class, () -> new TrendBudget(1, c));
        c.put(TrendBudget.Component.GAIN, Double.NaN);
        assertThrows(IllegalArgumentException.class, () -> new TrendBudget(1, c));
    }

    @Test
    void sampleStandardDeviation() {
        assertEquals(1.0, TrendBudget.std(new double[] {1, 2, 3}), 1e-12);
        assertEquals(0.0, TrendBudget.std(new double[] {4}), 0.0);
    }
}
