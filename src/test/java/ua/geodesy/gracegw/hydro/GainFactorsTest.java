package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.geodesy.gracegw.hydro.PolygonTest.ring;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.ReferencePeriod;
import ua.geodesy.gracegw.filter.FilterChain;
import ua.geodesy.gracegw.filter.GaussianFilter;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ua.geodesy.gracegw.sh.ShCoefficients;
import ua.geodesy.gracegw.sh.ShSynthesis;

/**
 * Коефіцієнти підсилення k = Σxy/Σx² (Landerer &amp; Swenson, 2012): модельне поле проходить той самий шлях,
 * що й дані GRACE (аналіз до n = N, коефіцієнти Стокса, фільтр, синтез з fₙ·βₙ).
 */
class GainFactorsTest {

    private static final int NMAX = 30;
    private static final double A = 6378136.3;
    private static final ReferencePeriod REF = new ReferencePeriod(2004.0, 2009.999);
    /**
     * Глобальна сітка моделі 1° і регіональна сітка результату з тими самими центрами клітинок (щоб
     * поклітинне порівняння не залежало від вибору найближчої клітинки моделі).
     */
    private static final GeographicGrid MODEL = GeographicGrid.regular(-90, 90, -180, 180, 1);
    private static final GeographicGrid TARGET = GeographicGrid.regular(43, 58, 16, 42, 1);

    /** Множники EWH: будь-які додатні, результат від них не залежить (ділимо й множимо на ті самі fₙ). */
    private static double[] factors() {
        double[] f = new double[NMAX + 1];
        for (int n = 0; n <= NMAX; n++) {
            f[n] = 0.5 * (2 * n + 1);
        }
        return f;
    }

    private static Map<String, RegionMask> masks(GeographicGrid g) {
        Polygon box = Polygon.of(List.<double[][]>of(ring(25, 46, 38, 46, 38, 52, 25, 52, 25, 46)));
        return Map.of("box", RegionMask.of(g, 4, List.of(box)));
    }

    /** Поле однієї сферичної гармоніки (n, m) у вузлах сітки, помножене на амплітуду. */
    private static double[][] harmonic(GeographicGrid g, int n, int m, double amp) {
        ShCoefficients x = new ShCoefficients(n);
        x.setC(n, m, amp);
        double[] ones = new double[n + 1];
        java.util.Arrays.fill(ones, 1.0);
        return ShSynthesis.grid(x, ones, g);
    }

    /** Ряд 2003–2010: поле(t) = sin 2πt · одне поле. */
    private static GainFactors.Result run(FilterChain chain, double[][] shape) {
        GainFactors g = new GainFactors(MODEL, TARGET, masks(MODEL), masks(TARGET), chain, factors(), A, NMAX);
        for (int k = 0; k < 96; k++) {
            double t = 2003 + (k + 0.5) / 12;
            double s = Math.sin(2 * Math.PI * t);
            double[][] f = new double[shape.length][shape[0].length];
            for (int i = 0; i < f.length; i++) {
                for (int j = 0; j < f[i].length; j++) {
                    f[i][j] = s * shape[i][j];
                }
            }
            g.add(t, f);
        }
        return g.result(REF);
    }

    @Test
    void singleHarmonicWithGaussGivesInverseWeight() {
        int n = 12;
        double r = 400e3;
        GainFactors.Result res = run(FilterChain.gauss(r), harmonic(MODEL, n, 3, 50));
        double beta = GaussianFilter.weights(r, A, NMAX)[n];
        // Похибка — від заміни значень у центрах клітинок 1° середніми по клітинках (≈ (nΔ)²/24).
        assertEquals(1 / beta, res.regionGain().get("box"), 5e-3 / beta);
        assertEquals(1 / beta, res.cellGain()[7][12], 5e-3 / beta);
    }

    @Test
    void withoutFilterGainIsOneForBandLimitedField() {
        GainFactors.Result res = run(FilterChain.none(), harmonic(MODEL, 8, 2, 30));
        assertEquals(1.0, res.regionGain().get("box"), 2e-3);
    }

    @Test
    void localisedSignalNeedsGainAboveOne() {
        // Стале поле в прямокутнику й нуль поза ним: згладжування виносить сигнал за межі, k > 1.
        double[][] shape = new double[MODEL.nlat()][MODEL.nlon()];
        for (int i = 0; i < MODEL.nlat(); i++) {
            for (int j = 0; j < MODEL.nlon(); j++) {
                double lat = MODEL.latitude(i);
                double lon = MODEL.longitude(j);
                shape[i][j] = lat > 46 && lat < 52 && lon > 25 && lon < 38 ? 100 : 0;
            }
        }
        double k = run(FilterChain.gauss(300e3), shape).regionGain().get("box");
        assertTrue(k > 1.1 && k < 3, "k = " + k);
    }

    @Test
    void oceanNanIsTreatedAsZeroInAnalysis() {
        double[][] shape = harmonic(MODEL, 6, 1, 20);
        shape[0][0] = Double.NaN;   // Антарктида: у GLDAS даних немає
        GainFactors.Result res = run(FilterChain.none(), shape);
        assertEquals(1.0, res.regionGain().get("box"), 2e-3);
        assertEquals(96, res.decimalYears().length);
        assertEquals(96, res.truth().get("box").length);
    }

    @Test
    void referencePeriodWithoutMonthsIsAnError() {
        GainFactors g = new GainFactors(MODEL, TARGET, masks(MODEL), masks(TARGET), FilterChain.none(), factors(), A,
                NMAX);
        g.add(2003.5, harmonic(MODEL, 2, 0, 1));
        assertThrows(IllegalStateException.class, () -> g.result(REF));
    }
}
