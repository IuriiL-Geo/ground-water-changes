package ua.geodesy.gracegw.corr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.PhysicalConstants;
import ua.geodesy.gracegw.corr.LoveNumbers.Frame;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ua.geodesy.gracegw.sh.ShCoefficients;
import ua.geodesy.gracegw.sh.ShSynthesis;

/** Множники за степенем для EWH і вертикальних зміщень (Wahr et al., 1998). */
class LoadFactorsTest {

    private static final double A = 6378136.3;

    /** Синтетичний набір: k′ₙ = −1/(n+1), h′ₙ = −n/(n+2), l′ₙ = 1/(n+3); k′0 = 0. */
    private static LoveNumbers synthetic(int nmax) {
        double[] h = new double[nmax + 1];
        double[] k = new double[nmax + 1];
        double[] l = new double[nmax + 1];
        for (int n = 1; n <= nmax; n++) {
            k[n] = n == 1 ? 0 : -1.0 / (n + 1);
            h[n] = -(double) n / (n + 2);
            l[n] = 1.0 / (n + 3);
        }
        return new LoveNumbers(LoveNumbers.Set.WANG2012, Frame.CE, h, k, l);
    }

    @Test
    void ewhFactorIsWahrEquation() {
        LoveNumbers ln = synthetic(10);
        double[] f = LoadFactors.ewhMillimetres(ln, A);
        assertEquals(11, f.length);
        for (int n = 0; n <= 10; n++) {
            double expected = A * PhysicalConstants.RHO_EARTH / (3 * PhysicalConstants.RHO_WATER)
                    * (2 * n + 1) / (1 + ln.k(n)) * 1000.0;
            assertEquals(expected, f[n], 1e-9 * expected);
        }
        // n = 0: a·ρe/(3ρw) ≈ 11 730 км.
        assertEquals(A * 5517 / 3000 * 1000, f[0], 1e-6);
    }

    @Test
    void displacementFactor() {
        LoveNumbers ln = synthetic(10);
        double[] u = LoadFactors.displacementMillimetres(ln, A);
        for (int n = 1; n <= 10; n++) {
            assertEquals(A * ln.h(n) / (1 + ln.k(n)) * 1000.0, u[n], 1e-9 * Math.abs(u[n]));
        }
        // ΔC̄00 = 0 (маса зберігається), тож множник n = 0 не впливає; задаємо 0 навіть за невідомого h′0.
        assertEquals(0.0, u[0], 0);
    }

    @Test
    void degreeOneUsesFrameOfLoveNumbers() {
        LoveNumbers cf = synthetic(3).inFrame(Frame.CF);
        double[] f = LoadFactors.ewhMillimetres(cf, A);
        assertEquals(A * PhysicalConstants.RHO_EARTH / (3 * PhysicalConstants.RHO_WATER) * 3 / (1 + cf.k(1)) * 1000,
                f[1], 1e-6);
    }

    /** Синтез одного коефіцієнта C̄20 на полюсі: P̄20(1) = √5, тож EWH = f₂·√5·C̄20. */
    @Test
    void singleCoefficientSynthesisGivesExpectedThickness() {
        LoveNumbers ln = synthetic(2);
        double[] f = LoadFactors.ewhMillimetres(ln, A);
        ShCoefficients x = new ShCoefficients(2);
        double c20 = 1e-10;
        x.setC(2, 0, c20);
        double atPole = ShSynthesis.point(x, f, 90.0, 0.0);
        assertEquals(f[2] * Math.sqrt(5) * c20, atPole, 1e-12);
        // Для k′2 ≈ −0,3 і C̄20 = 10⁻¹⁰ це ≈ 0,19 мм на полюсі.
        GeographicGrid g = GeographicGrid.regular(-90, 90, 0, 360, 10.0);
        double[][] v = ShSynthesis.grid(x, f, g);
        assertEquals(f[2] * Math.sqrt(5) * c20 * 0.5 * (3 * Math.pow(Math.sin(Math.toRadians(g.latitude(17))), 2) - 1),
                v[17][0], 1e-12);
    }

    @Test
    void radiusMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> LoadFactors.ewhMillimetres(synthetic(2), 0));
    }
}
