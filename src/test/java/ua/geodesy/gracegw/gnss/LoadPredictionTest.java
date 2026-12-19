package ua.geodesy.gracegw.gnss;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.LoadFactors;
import ua.geodesy.gracegw.corr.LoveNumbers;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ua.geodesy.gracegw.sh.ShCoefficients;
import ua.geodesy.gracegw.sh.ShSynthesis;

/** Прогноз зміщень станцій: аналітична перевірка одного коефіцієнта і шлях сітки моделі. */
class LoadPredictionTest {

    static final double A = 6378136.3;
    static final int NMAX = 20;

    /** Умовні числа Лява в CE (наближено до PREM за порядком величини). */
    static LoveNumbers love() {
        double[] h = new double[NMAX + 1];
        double[] k = new double[NMAX + 1];
        double[] l = new double[NMAX + 1];
        for (int n = 1; n <= NMAX; n++) {
            h[n] = -1.0 - 4.0 * n / (n + 3.0);
            k[n] = n == 1 ? 0.0 : -0.3 / n - 0.1;
            l[n] = 0.1 / n;
        }
        return new LoveNumbers(LoveNumbers.Set.WANG2012, LoveNumbers.Frame.CF, h, k, l);
    }

    @Test
    void unitC20GivesAnalyticDisplacement() {
        LoveNumbers love = love();
        ShCoefficients x = new ShCoefficients(4);
        x.setC(2, 0, 1e-10);
        x.setC(0, 0, 5e-9);
        double lat = 50.0;
        double[] w = LoadPrediction.weights(love, A, null, 4);
        double u = LoadPrediction.at(x, w, new double[] {lat}, new double[] {30.0})[0];
        double cosTheta = Math.sin(Math.toRadians(lat));
        // P̄20(cos θ) = √5·(3cos²θ − 1)/2; ΔC̄00 внеску не дає
        double p20 = Math.sqrt(5) * (3 * cosTheta * cosTheta - 1) / 2;
        double expected = A * love.h(2) / (1 + love.k(2)) * 1000 * 1e-10 * p20;
        assertEquals(expected, u, 1e-12 * Math.abs(expected) + 1e-15);
    }

    @Test
    void cmFrameChangesOnlyDegreeOneDisplacement() {
        // Зміщення відносно CM: h′1 = h′1(CE) − 1, k′1 — системи CF (у ній задано степінь 1 TN-13); n ≥ 2 — без змін.
        LoveNumbers cf = love();
        LoveNumbers ce = cf.inFrame(LoveNumbers.Frame.CE);
        double[] wcf = LoadPrediction.weights(cf, A, null, 4);
        double[] wcm = LoadPrediction.weights(cf, A, null, 4, LoveNumbers.Frame.CM);
        assertEquals(A * (ce.h(1) - 1.0) / (1.0 + cf.k(1)) * 1000, wcm[1], 1e-9);
        assertEquals(wcf[2], wcm[2]);
        assertEquals(wcf[4], wcm[4]);
        assertEquals(0.0, wcm[0]);
        assertEquals(wcf[1], LoadPrediction.weights(cf, A, null, 4, LoveNumbers.Frame.CF)[1], 1e-12);
    }

    @Test
    void filterWeightsMultiplyDegrees() {
        LoveNumbers love = love();
        double[] beta = new double[NMAX + 1];
        for (int n = 0; n <= NMAX; n++) {
            beta[n] = 0.5;
        }
        double[] w = LoadPrediction.weights(love, A, beta, 10);
        double[] u = LoadFactors.displacementMillimetres(love, A);
        assertEquals(11, w.length);
        assertEquals(0.5 * u[3], w[3], 1e-12);
        assertEquals(0.0, w[0]);
    }

    @Test
    void modelGridPathMatchesCoefficientPrediction() {
        // Поле EWH від одиничного ΔC̄21, ΔS̄32 на сітці 1°, далі ModelLoading → зміщення; має збігтися з прямим
        // прогнозом із коефіцієнтів (аналіз(синтез(x)) = x з точністю осереднення по клітинках).
        LoveNumbers love = love();
        ShCoefficients x = new ShCoefficients(NMAX);
        x.setC(2, 1, 1e-10);
        x.setS(3, 2, -2e-10);
        x.setC(1, 1, 3e-10);
        GeographicGrid g = GeographicGrid.regular(-90, 90, -180, 180, 1.0);
        double[][] ewh = ShSynthesis.grid(x, LoadFactors.ewhMillimetres(love, A), g);
        double[] lat = {50.4, 48.6, 45.0};
        double[] lon = {30.5, 22.3, 35.1};
        double[] direct = LoadPrediction.at(x, LoadPrediction.weights(love, A, null, NMAX), lat, lon);
        double[] viaGrid = new ModelLoading(love, A, NMAX).stations(ewh, g, lat, lon);
        // Внески окремих коефіцієнтів ≈ 2 мм, кожен відновлюється з відносною похибкою ~1e-4 (осереднення по
        // клітинках 1°), а в сумі вони майже компенсуються — тому допуск абсолютний: 1e-3 мм.
        for (int i = 0; i < lat.length; i++) {
            assertEquals(direct[i], viaGrid[i], 1e-3);
        }
    }

    @Test
    void modelGridPathInCmFrameMatchesCoefficientPrediction() {
        LoveNumbers love = love();
        ShCoefficients x = new ShCoefficients(NMAX);
        x.setC(1, 0, 2e-10);
        x.setS(1, 1, -1e-10);
        x.setC(2, 2, 1e-10);
        GeographicGrid g = GeographicGrid.regular(-90, 90, -180, 180, 1.0);
        double[][] ewh = ShSynthesis.grid(x, LoadFactors.ewhMillimetres(love, A), g);
        double[] lat = {50.4, 45.0};
        double[] lon = {30.5, 35.1};
        double[] direct = LoadPrediction.at(x, LoadPrediction.weights(love, A, null, NMAX, LoveNumbers.Frame.CM),
                lat, lon);
        double[] viaGrid = new ModelLoading(love, A, NMAX, LoveNumbers.Frame.CM).stations(ewh, g, lat, lon);
        for (int i = 0; i < lat.length; i++) {
            assertEquals(direct[i], viaGrid[i], 1e-3);
        }
    }

    @Test
    void modelGridNaNIsTreatedAsNoLoad() {
        LoveNumbers love = love();
        GeographicGrid g = GeographicGrid.regular(-90, 90, -180, 180, 1.0);
        double[][] ewh = new double[g.nlat()][g.nlon()];
        for (double[] row : ewh) {
            java.util.Arrays.fill(row, Double.NaN);
        }
        double[] u = new ModelLoading(love, A, NMAX).stations(ewh, g, new double[] {50}, new double[] {30});
        assertEquals(0.0, u[0], 1e-15);
    }
}
