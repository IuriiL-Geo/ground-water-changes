package ua.geodesy.gracegw.stats;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

/** Тренд місячного ряду з похибкою з урахуванням автокореляції залишків AR(1). */
class TrendFitTest {

    private static final int MONTHS = 240;

    /** Середини місяців, починаючи з січня 2003 р. */
    private static double[] months(int n) {
        double[] t = new double[n];
        for (int i = 0; i < n; i++) {
            t[i] = 2003 + (i + 0.5) / 12.0;
        }
        return t;
    }

    /** Ряд AR(1) xᵢ = ρ xᵢ₋₁ + εᵢ зі стаціонарним початком, σ — СКВ процесу. */
    private static double[] ar1(Random rnd, int n, double rho, double sigma) {
        double[] x = new double[n];
        double innov = sigma * Math.sqrt(1 - rho * rho);
        x[0] = sigma * rnd.nextGaussian();
        for (int i = 1; i < n; i++) {
            x[i] = rho * x[i - 1] + innov * rnd.nextGaussian();
        }
        return x;
    }

    @Test
    void exactModelIsRecovered() {
        double[] t = months(MONTHS);
        double[] y = new double[MONTHS];
        for (int i = 0; i < MONTHS; i++) {
            y[i] = 5 - 9.9 * (t[i] - 2013) + 30 * Math.cos(2 * Math.PI * (t[i] - 0.3))
                    + 4 * Math.sin(4 * Math.PI * t[i]);
        }
        TrendFit.Result r = TrendFit.fit(t, y, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
        assertEquals(-9.9, r.trend(), 1e-9);
        assertEquals(30.0, r.annualAmplitude(), 1e-9);
        assertEquals(MONTHS, r.n());
        assertEquals(0.0, r.sigmaWhite(), 1e-9);
    }

    @Test
    void whiteNoiseGivesNearlyWhiteSigma() {
        Random rnd = new Random(1);
        double[] t = months(MONTHS);
        double[] y = ar1(rnd, MONTHS, 0.0, 10.0);
        TrendFit.Result r = TrendFit.fit(t, y, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
        // Для білого шуму ρ₁ ≈ 0 (СКВ оцінки ≈ 1/√n ≈ 0,065), тож σ_AR ≈ σ_білий.
        assertTrue(Math.abs(r.rho1()) < 0.2, "ρ₁ = " + r.rho1());
        assertTrue(r.sigma() >= r.sigmaWhite());
        assertEquals(r.sigmaWhite(), r.sigma(), 0.25 * r.sigmaWhite());
    }

    @Test
    void ar1SigmaMatchesMonteCarloSpread() {
        // 500 реалізацій AR(1) з ρ = 0,6: σ_AR має відтворювати емпіричне СКВ оцінок тренду,
        // а σ_білий — занижувати його приблизно в √((1 + ρ)/(1 − ρ)) = 2 рази.
        Random rnd = new Random(42);
        double[] t = months(MONTHS);
        int runs = 500;
        double sum = 0;
        double sum2 = 0;
        double sigmaAr = 0;
        double sigmaWhite = 0;
        for (int k = 0; k < runs; k++) {
            double[] y = ar1(rnd, MONTHS, 0.6, 10.0);
            TrendFit.Result r = TrendFit.fit(t, y, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
            sum += r.trend();
            sum2 += r.trend() * r.trend();
            sigmaAr += r.sigma() / runs;
            sigmaWhite += r.sigmaWhite() / runs;
        }
        double mean = sum / runs;
        double empirical = Math.sqrt(sum2 / runs - mean * mean);
        System.out.printf(java.util.Locale.ROOT, "AR(1) ρ = 0,6, %d рядів по %d міс.: СКВ трендів %.4f, середня σ_AR %.4f, "
                + "середня σ_білий %.4f%n", runs, MONTHS, empirical, sigmaAr, sigmaWhite);
        assertEquals(empirical, sigmaAr, 0.15 * empirical, "σ_AR проти емпіричного розкиду");
        assertTrue(sigmaWhite < 0.7 * empirical, "σ_білий має бути заниженим");
    }

    @Test
    void windowSelectsPeriod() {
        double[] t = months(MONTHS);
        double[] y = new double[MONTHS];
        for (int i = 0; i < MONTHS; i++) {
            // Злам тренду в 2012.0: до нього +2, після −8 мм/рік.
            y[i] = t[i] < 2012 ? 2 * (t[i] - 2012) : -8 * (t[i] - 2012);
        }
        TrendFit.Result r = TrendFit.fit(t, y, 2012.0, 2020.0);
        assertEquals(-8.0, r.trend(), 1e-9);
        assertEquals(96, r.n());
        assertEquals(2016.0, r.tRef(), 1e-9);
    }

    @Test
    void gapsBreakLagOnePairs() {
        // Ряд з пропуском: пари через пропуск (Δt > 1,5 міс.) не входять в оцінку ρ₁.
        Random rnd = new Random(7);
        double[] t = months(MONTHS);
        double[] y = ar1(rnd, MONTHS, 0.5, 10.0);
        for (int i = 100; i < 111; i++) {
            y[i] = Double.NaN;
        }
        TrendFit.Result r = TrendFit.fit(t, y, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
        assertEquals(MONTHS - 11, r.n());
        assertEquals(MONTHS - 11 - 2, r.pairs());
        assertTrue(r.rho1() > 0.3 && r.rho1() < 0.7, "ρ₁ = " + r.rho1());
    }

    @Test
    void negativeAutocorrelationDoesNotShrinkSigma() {
        double[] t = months(MONTHS);
        double[] y = new double[MONTHS];
        for (int i = 0; i < MONTHS; i++) {
            y[i] = (i % 2 == 0 ? 1 : -1);
        }
        TrendFit.Result r = TrendFit.fit(t, y, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
        assertTrue(r.rho1() < 0);
        assertEquals(r.sigmaWhite(), r.sigma(), 0.0);
        assertEquals(r.n(), r.nEff(), 0.0);
    }

    @Test
    void tooFewValuesAreRejected() {
        double[] t = months(8);
        double[] y = new double[8];
        assertThrows(IllegalArgumentException.class,
                () -> TrendFit.fit(t, y, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY));
    }
}
