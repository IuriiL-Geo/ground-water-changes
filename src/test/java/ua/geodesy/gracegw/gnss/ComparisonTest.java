package ua.geodesy.gracegw.gnss;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.stats.HarmonicFit;

/** Показники порівняння ГНСС з прогнозом на синтетичних місячних рядах. */
class ComparisonTest {

    private static final List<YearMonth> MONTHS = new ArrayList<>();
    private static final double[] T;

    static {
        for (YearMonth m = YearMonth.of(2004, 1); m.isBefore(YearMonth.of(2016, 1)); m = m.plusMonths(1)) {
            MONTHS.add(m);
        }
        T = new double[MONTHS.size()];
        for (int i = 0; i < T.length; i++) {
            T[i] = MONTHS.get(i).getYear() + (MONTHS.get(i).getMonthValue() - 0.5) / 12.0;
        }
    }

    private static double wave(double a, double phaseYear, double t) {
        return a * Math.cos(2 * Math.PI * (t - phaseYear));
    }

    @Test
    void amplitudeRatioAndPhaseDifference() {
        double[] g = new double[T.length];
        double[] p = new double[T.length];
        for (int i = 0; i < T.length; i++) {
            g[i] = 2.0 * (T[i] - 2010) + wave(5.0, 0.50, T[i]) + 0.3 * Math.sin(17.0 * i);
            p[i] = wave(2.5, 0.45, T[i]);
        }
        Comparison.Metrics m = Comparison.compare(MONTHS, T, g, p, 2010.0);
        assertEquals(T.length, m.months());
        assertEquals(0.5, m.amplitudeRatio(), 0.02);
        assertEquals(0.05 * HarmonicFit.DAYS_PER_YEAR, m.phaseDifferenceDays(), 1.5);
        assertTrue(m.rDetrended() > 0.9, "r = " + m.rDetrended());
        assertTrue(m.annualAmplitudeReductionPct() > 40 && m.annualAmplitudeReductionPct() < 60);
        assertTrue(m.wrmsReductionPct() > 0);
    }

    @Test
    void perfectPredictionRemovesSeasonCompletely() {
        double[] g = new double[T.length];
        double[] p = new double[T.length];
        for (int i = 0; i < T.length; i++) {
            p[i] = wave(4.0, 0.3, T[i]) + 0.5 * Math.cos(2 * Math.PI * 3.3 * T[i]);
            g[i] = 1.5 * (T[i] - 2010) + p[i];
        }
        g[5] = Double.NaN;
        Comparison.Metrics m = Comparison.compare(MONTHS, T, g, p, 2010.0);
        assertEquals(T.length - 1, m.months());
        assertEquals(1.0, m.amplitudeRatio(), 1e-9);
        assertEquals(0.0, m.phaseDifferenceDays(), 1e-6);
        assertEquals(100.0, m.annualAmplitudeReductionPct(), 1e-6);
        assertEquals(100.0, m.wrmsReductionPct(), 1e-6);
    }

    @Test
    void phaseDifferenceWrapsToHalfYear() {
        assertEquals(-20.0, Comparison.wrapDays(345.25), 1e-9);
        assertEquals(20.0, Comparison.wrapDays(-345.25), 1e-9);
        assertEquals(100.0, Comparison.wrapDays(100.0), 1e-9);
    }
}
