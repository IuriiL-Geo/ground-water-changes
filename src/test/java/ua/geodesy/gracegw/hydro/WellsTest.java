package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.ReferencePeriod;
import ua.geodesy.gracegw.io.EugmReader;

/** Відбір свердловин, ряди на осі місяців GRACE, аномалії, z-оцінки і середнє регіону. */
class WellsTest {

    private static final ReferencePeriod REF = new ReferencePeriod(2004.0, 2009.999);

    private static EugmReader.Point point(String type, double depth) {
        return new EugmReader.Point("X", 30, 50, 100, depth, "p", "a", "porous", type);
    }

    @Test
    void keepsOnlyUnconfinedOrUnknownShallowWells() {
        assertTrue(Wells.usable(point("unconfined", 15)));
        assertTrue(Wells.usable(point("unknown", Double.NaN)), "невідомий тип і глибина — беремо");
        assertTrue(Wells.usable(point("", 20)));
        assertFalse(Wells.usable(point("confined", 15)));
        assertFalse(Wells.usable(point("confinedSubartesian", 15)));
        assertFalse(Wells.usable(point("confined artesian", 15)));
        assertFalse(Wells.usable(point("unconfined", HydroConstants.WELL_MAX_DEPTH_M + 1)));
    }

    @Test
    void levelsAreSampledOnGraceAxis() {
        SortedMap<YearMonth, Double> lv = new TreeMap<>();
        lv.put(YearMonth.of(2003, 1), 10.0);
        lv.put(YearMonth.of(2003, 3), 12.0);
        List<YearMonth> axis = List.of(YearMonth.of(2003, 1), YearMonth.of(2003, 2), YearMonth.of(2003, 3));
        double[] h = Wells.onAxis(lv, axis);
        assertEquals(10.0, h[0], 0.0);
        assertTrue(Double.isNaN(h[1]), "пропуск не заповнюється");
        assertEquals(12.0, h[2], 0.0);
    }

    private static List<YearMonth> axis(YearMonth from, int n) {
        List<YearMonth> a = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            a.add(from.plusMonths(k));
        }
        return a;
    }

    @Test
    void anomalyIsRelativeToReferencePeriodWhenCovered() {
        List<YearMonth> ax = axis(YearMonth.of(2002, 4), 200);
        double[] h = new double[ax.size()];
        for (int k = 0; k < h.length; k++) {
            int y = ax.get(k).getYear();
            h[k] = 100.0 + (y >= 2004 && y <= 2009 ? 1.0 : 3.0);
        }
        Wells.Anomaly a = Wells.anomaly(ax, h, REF);
        assertTrue(a.fullReference());
        assertEquals(0.0, a.values()[ax.indexOf(YearMonth.of(2005, 6))], 1e-12);
        assertEquals(2.0, a.values()[ax.indexOf(YearMonth.of(2012, 6))], 1e-12);
    }

    @Test
    void anomalyFallsBackToOwnMeanWhenReferenceIsPoorlyCovered() {
        List<YearMonth> ax = axis(YearMonth.of(2002, 4), 200);
        double[] h = new double[ax.size()];
        for (int k = 0; k < h.length; k++) {
            // Ряд починається у 2008 р.: опорний період покрито менше ніж на 70 %.
            h[k] = ax.get(k).getYear() < 2008 ? Double.NaN : 50.0 + (k % 2);
        }
        Wells.Anomaly a = Wells.anomaly(ax, h, REF);
        assertFalse(a.fullReference());
        double sum = 0;
        int n = 0;
        for (double v : a.values()) {
            if (!Double.isNaN(v)) {
                sum += v;
                n++;
            }
        }
        assertEquals(0.0, sum / n, 1e-12, "середнє всього ряду — нуль");
    }

    @Test
    void zScoreHasZeroMeanAndUnitDeviation() {
        double[] z = Wells.zScore(new double[] {1, 2, Double.NaN, 3, 4, 5});
        double s = 0;
        double s2 = 0;
        int n = 0;
        for (double v : z) {
            if (!Double.isNaN(v)) {
                s += v;
                s2 += v * v;
                n++;
            }
        }
        assertEquals(5, n);
        assertEquals(0.0, s / n, 1e-12);
        assertEquals(1.0, Math.sqrt(s2 / (n - 1)), 1e-12, "СКВ з дільником n − 1");
        assertTrue(Double.isNaN(z[2]));
    }

    @Test
    void regionMeanAveragesAvailableWells() {
        double[] m = Wells.regionMean(List.of(new double[] {1, Double.NaN, Double.NaN},
                new double[] {3, 4, Double.NaN}));
        assertEquals(2.0, m[0], 0.0);
        assertEquals(4.0, m[1], 0.0);
        assertTrue(Double.isNaN(m[2]));
    }

    @Test
    void countsMonthsInGraceEra() {
        SortedMap<YearMonth, Double> lv = new TreeMap<>();
        for (int k = 0; k < 30; k++) {
            lv.put(YearMonth.of(2001, 1).plusMonths(k), 1.0);
        }
        // 2001-01 … 2003-06: у ері GRACE (з 2002-04) — 15 місяців.
        assertEquals(15, Wells.monthsSince(lv, YearMonth.of(2002, 4)));
    }
}
