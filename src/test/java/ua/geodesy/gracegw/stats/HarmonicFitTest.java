package ua.geodesy.gracegw.stats;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

/** Тести МНК-моделі зсув + тренд + гармоніки + стрибки на синтетичних рядах. */
class HarmonicFitTest {

    /** Щодобові епохи (десятковий рік) від t0 протягом years років. */
    private static double[] daily(double t0, double years) {
        int n = (int) Math.round(years * HarmonicFit.DAYS_PER_YEAR);
        double[] t = new double[n];
        for (int i = 0; i < n; i++) {
            t[i] = t0 + i / HarmonicFit.DAYS_PER_YEAR;
        }
        return t;
    }

    /** A·cos(2πk(t − φ)), φ — частка року максимуму. */
    private static double wave(double a, int k, double phaseYear, double t) {
        return a * Math.cos(2 * Math.PI * k * (t - phaseYear));
    }

    @Test
    void recoversTrendAnnualAndSemiannualExactly() {
        double[] t = daily(2005.0, 8);
        double[] y = new double[t.length];
        double phiA = 200 / HarmonicFit.DAYS_PER_YEAR;
        double phiS = 40 / HarmonicFit.DAYS_PER_YEAR;
        for (int i = 0; i < t.length; i++) {
            y[i] = 7.0 + 1.5 * (t[i] - 2010.0) + wave(3.0, 1, phiA, t[i]) + wave(1.2, 2, phiS, t[i]);
        }
        HarmonicFit.Result r = HarmonicFit.fit(t, y, null, 2010.0, true, new double[0]);
        assertEquals(7.0, r.offset(), 1e-9);
        assertEquals(1.5, r.trend(), 1e-9);
        assertEquals(3.0, r.annual().amplitude(), 1e-9);
        assertEquals(200.0, r.annual().phaseDays(), 1e-6);
        assertEquals(1.2, r.semiannual().amplitude(), 1e-9);
        assertEquals(40.0, r.semiannual().phaseDays(), 1e-6);
        assertEquals(0.0, r.wrms(), 1e-9);
        assertEquals(t.length, r.used());
    }

    @Test
    void phaseWrapsAroundNewYear() {
        double[] t = daily(2003.0, 5);
        double[] y = new double[t.length];
        double phi = 360 / HarmonicFit.DAYS_PER_YEAR;
        for (int i = 0; i < t.length; i++) {
            y[i] = wave(2.0, 1, phi, t[i]);
        }
        HarmonicFit.Result r = HarmonicFit.fit(t, y, null, 2005.0, false, new double[0]);
        assertEquals(360.0, r.annual().phaseDays(), 1e-6);
        assertNull(r.semiannual());
    }

    @Test
    void estimatesHeavisideStepAndSkipsStepsOutsideData() {
        double[] t = daily(2008.0, 6);
        double[] y = new double[t.length];
        for (int i = 0; i < t.length; i++) {
            y[i] = 0.5 * (t[i] - 2011.0) + wave(4.0, 1, 0.3, t[i]) + (t[i] >= 2010.5 ? -6.0 : 0.0);
        }
        HarmonicFit.Result r = HarmonicFit.fit(t, y, null, 2011.0, true, new double[] {2001.0, 2010.5, 2030.0});
        assertTrue(Double.isNaN(r.steps()[0]), "стрибок до початку ряду не оцінюється");
        assertEquals(-6.0, r.steps()[1], 1e-9);
        assertTrue(Double.isNaN(r.steps()[2]), "стрибок після кінця ряду не оцінюється");
        assertEquals(0.5, r.trend(), 1e-9);
        assertEquals(4.0, r.annual().amplitude(), 1e-9);
        // модель без стрибка: залишки мають стрибок
        double[] m = r.model(t);
        assertEquals(y[0], m[0], 1e-9);
        assertEquals(y[t.length - 1], m[t.length - 1], 1e-9);
    }

    @Test
    void skipsGapsAndHonoursWeights() {
        double[] t = daily(2010.0, 4);
        double[] y = new double[t.length];
        double[] s = new double[t.length];
        for (int i = 0; i < t.length; i++) {
            y[i] = 2.0 + wave(3.0, 1, 0.5, t[i]);
            s[i] = 1.0;
        }
        for (int i = 100; i < 200; i++) {
            y[i] = Double.NaN;
        }
        // викид із дуже великою σ майже не впливає
        y[500] += 1000.0;
        s[500] = 1e6;
        HarmonicFit.Result r = HarmonicFit.fit(t, y, s, 2012.0, true, new double[0]);
        assertEquals(t.length - 100, r.used());
        assertEquals(3.0, r.annual().amplitude(), 1e-6);
        assertEquals(2.0, r.offset(), 1e-6);
    }

    @Test
    void formalErrorsMatchWhiteNoise() {
        Random rnd = new Random(20261218L);
        double[] t = daily(2004.0, 10);
        double[] y = new double[t.length];
        double sigma = 3.0;
        for (int i = 0; i < t.length; i++) {
            y[i] = wave(5.0, 1, 0.6, t[i]) + sigma * rnd.nextGaussian();
        }
        HarmonicFit.Result r = HarmonicFit.fit(t, y, null, 2009.0, true, new double[0]);
        // білий шум: σ(A) ≈ σ·√(2/n), WRMS ≈ σ
        double expected = sigma * Math.sqrt(2.0 / t.length);
        assertEquals(expected, r.annual().amplitudeSigma(), 0.1 * expected);
        assertEquals(sigma, r.wrms(), 0.05 * sigma);
        assertEquals(5.0, r.annual().amplitude(), 4 * expected);
        // σ фази (доби) ≈ σ(A)/A рад
        double phaseSigmaDays = expected / 5.0 * HarmonicFit.DAYS_PER_YEAR / (2 * Math.PI);
        assertEquals(phaseSigmaDays, r.annual().phaseSigmaDays(), 0.15 * phaseSigmaDays);
    }

    @Test
    void wrmsOfSeries() {
        assertEquals(Math.sqrt((1 + 4 + 9) / 3.0), HarmonicFit.wrms(new double[] {1, -2, 3, Double.NaN}, null), 1e-12);
        // ваги 1/σ²: (1·1 + 0.25·16)/(1 + 0.25) = 4
        assertEquals(2.0, HarmonicFit.wrms(new double[] {1, 4}, new double[] {1, 2}), 1e-12);
    }

    @Test
    void rejectsTooShortSeries() {
        double[] t = {2010.0, 2010.1, 2010.2};
        double[] y = {1, 2, 3};
        assertThrows(IllegalArgumentException.class, () -> HarmonicFit.fit(t, y, null, 2010.0, true, new double[0]));
    }
}
