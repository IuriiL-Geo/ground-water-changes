package ua.geodesy.gracegw.stats;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Кореляція рядів на осі місяців: r Пірсона, ефективна кількість ступенів свободи, запізнення. */
class CorrelationTest {

    private static List<YearMonth> months(int n) {
        List<YearMonth> m = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            m.add(YearMonth.of(2002, 4).plusMonths(k));
        }
        return m;
    }

    @Test
    void pearsonOfLinearSeriesIsPlusOrMinusOneAndSkipsNaN() {
        double[] x = {1, 2, 3, Double.NaN, 5, 6};
        double[] y = {3, 5, 7, 100, Double.NaN, 13};
        Correlation.Result r = Correlation.pearson(months(6), x, y);
        assertEquals(1.0, r.r(), 1e-12);
        assertEquals(4, r.n(), "пари з NaN пропущено");
        double[] z = {-1, -2, -3, 0, -5, -6};
        assertEquals(-1.0, Correlation.pearson(months(6), x, z).r(), 1e-12);
    }

    @Test
    void whiteNoiseKeepsAlmostAllDegreesOfFreedom() {
        Random rnd = new Random(11);
        int n = 4000;
        double[] x = new double[n];
        double[] y = new double[n];
        for (int k = 0; k < n; k++) {
            x[k] = rnd.nextGaussian();
            y[k] = rnd.nextGaussian();
        }
        Correlation.Result r = Correlation.pearson(months(n), x, y);
        assertEquals(n, r.effectiveN(), 0.06 * n);
        assertTrue(r.p() > 0.01, "некорельований шум не дає значущої кореляції: p = " + r.p());
    }

    /**
     * Два незалежні процеси AR(1) з φ = 0,8: ефективна кількість n·(1 − φ²)/(1 + φ²) ≈ 0,22·n
     * (Bartlett, 1935; Afyouni et al., 2019, рівн. 6 [перевірити]).
     */
    @Test
    void autocorrelationReducesEffectiveN() {
        Random rnd = new Random(5);
        int n = 20000;
        double phi = 0.8;
        double[] x = new double[n];
        double[] y = new double[n];
        for (int k = 1; k < n; k++) {
            x[k] = phi * x[k - 1] + rnd.nextGaussian();
            y[k] = phi * y[k - 1] + rnd.nextGaussian();
        }
        Correlation.Result r = Correlation.pearson(months(n), x, y);
        double expected = n * (1 - phi * phi) / (1 + phi * phi);
        assertEquals(expected, r.effectiveN(), 0.1 * expected);
    }

    @Test
    void strongCorrelationIsSignificant() {
        int n = 120;
        double[] x = new double[n];
        double[] y = new double[n];
        Random rnd = new Random(3);
        for (int k = 0; k < n; k++) {
            x[k] = Math.sin(2 * Math.PI * k / 12.0) + 0.1 * rnd.nextGaussian();
            y[k] = x[k] + 0.3 * rnd.nextGaussian();
        }
        Correlation.Result r = Correlation.pearson(months(n), x, y);
        assertTrue(r.r() > 0.9);
        assertTrue(r.p() < 1e-3, "p = " + r.p());
    }

    /** y запізнюється на 2 місяці відносно x: y(m) = x(m − 2) → найкраще запізнення +2 з r ≈ 1. */
    @Test
    void lagOfDelayedSeriesIsFound() {
        int n = 150;
        List<YearMonth> m = months(n);
        double[] x = new double[n];
        double[] y = new double[n];
        for (int k = 0; k < n; k++) {
            x[k] = Math.sin(2 * Math.PI * k / 12.0) + 0.3 * Math.sin(2 * Math.PI * k / 41.0);
            y[k] = k >= 2 ? x[k - 2] : Double.NaN;
        }
        Correlation.Lag lag = Correlation.bestLag(m, x, y, 6);
        assertEquals(2, lag.lag());
        assertEquals(1.0, lag.r(), 1e-12);
        assertEquals(13, lag.byLag().length, "r для запізнень −6…+6");
    }

    /** Запізнення рахується за календарем: пропуски місяців (перерва GRACE/GRACE-FO) не зсувають пари. */
    @Test
    void lagUsesCalendarMonthsAcrossGaps() {
        List<YearMonth> m = new ArrayList<>();
        List<Double> xs = new ArrayList<>();
        List<Double> ys = new ArrayList<>();
        for (int k = 0; k < 200; k++) {
            if (k >= 60 && k < 71) {
                continue;   // перерва 11 місяців
            }
            m.add(YearMonth.of(2010, 1).plusMonths(k));
            xs.add(Math.cos(2 * Math.PI * k / 12.0) + 0.5 * Math.sin(2 * Math.PI * k / 37.0));
            ys.add(Math.cos(2 * Math.PI * (k - 3) / 12.0) + 0.5 * Math.sin(2 * Math.PI * (k - 3) / 37.0));
        }
        Correlation.Lag lag = Correlation.bestLag(m, xs.stream().mapToDouble(Double::doubleValue).toArray(),
                ys.stream().mapToDouble(Double::doubleValue).toArray(), 6);
        assertEquals(3, lag.lag());
        assertEquals(1.0, lag.r(), 1e-12);
    }

    @Test
    void rejectsDifferentLengths() {
        assertThrows(IllegalArgumentException.class,
                () -> Correlation.pearson(months(3), new double[3], new double[2]));
    }
}
