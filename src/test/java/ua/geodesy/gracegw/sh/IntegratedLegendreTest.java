package ua.geodesy.gracegw.sh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * Тести інтегралів ĪP̄nm(θ₁, θ₂) = ∫_{θ₁}^{θ₂} P̄nm(cos θ) sin θ dθ = ∫_{cos θ₂}^{cos θ₁} P̄nm(t) dt.
 */
class IntegratedLegendreTest {

    private static final double DEG = Math.PI / 180.0;
    private static final double TOL = 1e-14;

    /** Смуги: 1° біля полюса й екватора, 0,25°, широка смуга, уся сфера. */
    private static final double[][] BANDS = {
        {0.0, 1.0 * DEG}, {44.0 * DEG, 45.0 * DEG}, {89.75 * DEG, 90.0 * DEG}, {Math.PI - 1.0 * DEG, Math.PI},
        {0.3, 2.5}, {0.0, Math.PI}
    };

    /**
     * Первісна F(t) функції P̄n0(t). З ∫Pₙ dt = (Pₙ₊₁ − Pₙ₋₁)/(2n+1) (Abramowitz &amp; Stegun, 1964,
     * рівн. 8.5.3 [перевірити]) і P̄n0 = √(2n+1)·Pₙ:
     * F = (P̄n+1,0/√(2n+3) − P̄n−1,0/√(2n−1))/√(2n+1) для n ≥ 1; F = t для n = 0.
     */
    private static double antiderivative(double[] p, double t, int n) {
        if (n == 0) {
            return t;
        }
        double up = p[NormalizedLegendre.index(n + 1, 0)] / Math.sqrt(2.0 * n + 3.0);
        double down = p[NormalizedLegendre.index(n - 1, 0)] / Math.sqrt(2.0 * n - 1.0);
        return (up - down) / Math.sqrt(2.0 * n + 1.0);
    }

    @Test
    void zonalIntegralsMatchClosedForm() {
        int nmax = 360;
        IntegratedLegendre il = new IntegratedLegendre(nmax);
        NormalizedLegendre leg = new NormalizedLegendre(nmax + 1);
        double[] out = new double[NormalizedLegendre.size(nmax)];
        double maxErr = 0.0;
        for (double[] band : BANDS) {
            il.integrate(band[0], band[1], out);
            double[] p1 = new double[NormalizedLegendre.size(nmax + 1)];
            double[] p2 = new double[NormalizedLegendre.size(nmax + 1)];
            leg.compute(Math.cos(band[0]), Math.sin(band[0]), p1);
            leg.compute(Math.cos(band[1]), Math.sin(band[1]), p2);
            for (int n = 0; n <= nmax; n++) {
                double exact = antiderivative(p1, Math.cos(band[0]), n) - antiderivative(p2, Math.cos(band[1]), n);
                double err = Math.abs(out[NormalizedLegendre.index(n, 0)] - exact);
                maxErr = Math.max(maxErr, err);
            }
        }
        System.out.printf("ĪP̄n0, N = 360: макс. відхилення від замкненої формули %.2e%n", maxErr);
        assertEquals(0.0, maxErr, 1e-13);
    }

    @Test
    void lowDegreeClosedForms() {
        IntegratedLegendre il = new IntegratedLegendre(2);
        double[] out = new double[NormalizedLegendre.size(2)];
        for (double[] band : BANDS) {
            double a = band[0];
            double b = band[1];
            il.integrate(a, b, out);
            // P̄11 = √3·sin θ: ∫ √3 sin²θ dθ = √3·[θ/2 − sin 2θ/4].
            double i11 = Math.sqrt(3.0) * ((b - a) / 2.0 - (Math.sin(2 * b) - Math.sin(2 * a)) / 4.0);
            assertEquals(i11, out[NormalizedLegendre.index(1, 1)], TOL);
            // P̄22 = (√15/2)·sin²θ: ∫ (√15/2) sin³θ dθ = (√15/2)·[−cos θ + cos³θ/3].
            double i22 = Math.sqrt(15.0) / 2.0
                    * ((-Math.cos(b) + Math.pow(Math.cos(b), 3) / 3.0) - (-Math.cos(a) + Math.pow(Math.cos(a), 3) / 3.0));
            assertEquals(i22, out[NormalizedLegendre.index(2, 2)], TOL);
        }
    }

    @Test
    void bandsOfGlobalGridSumToSphere() {
        // Σ по смугах ĪP̄n0 = ∫₋₁¹ P̄n0 dt = 2·δn0.
        int nmax = 96;
        IntegratedLegendre il = new IntegratedLegendre(nmax);
        double[] out = new double[NormalizedLegendre.size(nmax)];
        double[] sum = new double[NormalizedLegendre.size(nmax)];
        for (int i = 0; i < 180; i++) {
            il.integrate(i * DEG, i == 179 ? Math.PI : (i + 1) * DEG, out);
            for (int k = 0; k < sum.length; k++) {
                sum[k] += out[k];
            }
        }
        assertEquals(2.0, sum[0], TOL);
        for (int n = 1; n <= nmax; n++) {
            assertEquals(0.0, sum[NormalizedLegendre.index(n, 0)], TOL, "n = " + n);
        }
    }

    @Test
    void integralIsAdditive() {
        int nmax = 96;
        IntegratedLegendre il = new IntegratedLegendre(nmax);
        int size = NormalizedLegendre.size(nmax);
        double[] whole = new double[size];
        double[] left = new double[size];
        double[] right = new double[size];
        double a = 0.4;
        double b = 0.43;
        double c = 1.1;
        il.integrate(a, c, whole);
        il.integrate(a, b, left);
        il.integrate(b, c, right);
        for (int k = 0; k < size; k++) {
            assertEquals(whole[k], left[k] + right[k], TOL, "k = " + k);
        }
    }

    @Test
    void doublingNodesDoesNotChangeResult() {
        for (int nmax : new int[] {96, 360}) {
            IntegratedLegendre il = new IntegratedLegendre(nmax);
            int size = NormalizedLegendre.size(nmax);
            double[] def = new double[size];
            double[] dbl = new double[size];
            double maxDiff = 0.0;
            for (double width : new double[] {1.0 * DEG, 0.25 * DEG}) {
                for (double start : new double[] {0.0, 30.0 * DEG, 90.0 * DEG - width, Math.PI - width}) {
                    int k = IntegratedLegendre.defaultNodes(nmax, width);
                    double end = Math.min(start + width, Math.PI);
                    il.integrate(start, end, k, def);
                    il.integrate(start, end, 2 * k, dbl);
                    for (int i = 0; i < size; i++) {
                        maxDiff = Math.max(maxDiff, Math.abs(def[i] - dbl[i]));
                    }
                }
            }
            System.out.printf("ĪP̄nm, N = %d: зміна при подвоєнні вузлів %.2e%n", nmax, maxDiff);
            assertEquals(0.0, maxDiff, TOL);
        }
    }

    @Test
    void rejectsInvalidBands() {
        IntegratedLegendre il = new IntegratedLegendre(4);
        double[] out = new double[NormalizedLegendre.size(4)];
        assertThrows(IllegalArgumentException.class, () -> il.integrate(0.5, 0.4, out));
        assertThrows(IllegalArgumentException.class, () -> il.integrate(-0.1, 0.4, out));
        assertThrows(IllegalArgumentException.class, () -> il.integrate(3.0, 3.2, out));
        assertThrows(IllegalArgumentException.class, () -> il.integrate(0.1, 0.2, new double[3]));
    }
}
