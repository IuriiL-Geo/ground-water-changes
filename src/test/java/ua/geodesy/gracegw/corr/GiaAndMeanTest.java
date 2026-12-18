package ua.geodesy.gracegw.corr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.geodesy.gracegw.sh.ShCoefficients;

/** Модель GIA (формат GravIS SHM), віднімання тренду GIA і середнього поля за опорний період. */
class GiaAndMeanTest {

    @TempDir
    Path dir;

    private static final String GIA = """
            header:
              non-standard_attributes:
                normalization         : fully normalized
                earth_gravity_param   :
                  units               : m3/s2
                  value               : 3.9860044150E+14
                mean_equator_radius   :
                  units               : meters
                  value               : 6.3781364600E+06
            # End of YAML header
            GRDOTA    0    0 0.000000000000E+00 0.000000000000E+00
            GRDOTA    1    0 0.000000000000E+00 0.000000000000E+00
            GRDOTA    1    1 0.000000000000E+00 0.000000000000E+00
            GRDOTA    2    0 0.138173003000E-10 0.000000000000E+00
            GRDOTA    2    1 -.251920132000E-11 0.118534912000E-10
            GRDOTA    2    2 -.298868819000E-11 0.931726524000E-13
            GRDOTA    3    0 0.194098757000E-11 0.000000000000E+00
            GRDOTA    3    1 0.834789511000E-12 -.794677710000E-11
            GRDOTA    3    2 -.409388180000E-11 0.119825404000E-11
            GRDOTA    3    3 0.809426850000E-13 0.171800577000E-11
            """;

    private Path gia(String text) throws IOException {
        Path p = dir.resolve("gia.txt");
        Files.writeString(p, text);
        return p;
    }

    @Test
    void readsRatesAndHeader() throws IOException {
        GiaModel m = GiaModel.read(gia(GIA));
        assertEquals(3, m.rates().maxDegree());
        assertEquals(0.138173003e-10, m.rates().c(2, 0), 0);
        assertEquals(-0.794677710e-11, m.rates().s(3, 1), 0);
        assertEquals(3.9860044150e14, m.gm(), 0);
        assertEquals(6.37813646e6, m.radius(), 0);
    }

    @Test
    void notFullyNormalizedIsError() throws IOException {
        Path p = gia(GIA.replace("fully normalized", "unnormalized"));
        assertThrows(IllegalArgumentException.class, () -> GiaModel.read(p));
    }

    /** C̄′ = C̄·(GM/GM′)·(a/a′)ⁿ: той самий потенціал з іншими GM′, a′ (Heiskanen &amp; Moritz, 1967). */
    @Test
    void rescaledToGsmConstants() throws IOException {
        GiaModel m = GiaModel.read(gia(GIA));
        double a = 6378136.3;
        double gm = 3.986004415e14 * (1 + 1e-9);
        ShCoefficients r = m.ratesFor(gm, a, 2);
        assertEquals(2, r.maxDegree());
        double q = (3.9860044150e14 / gm) * Math.pow(6.37813646e6 / a, 2);
        assertEquals(0.138173003e-10 * q, r.c(2, 0), 1e-25);
        assertEquals(0.931726524e-13 * q, r.s(2, 2), 1e-28);
    }

    @Test
    void ratesBeyondModelAreError() throws IOException {
        GiaModel m = GiaModel.read(gia(GIA));
        assertThrows(IllegalArgumentException.class, () -> m.ratesFor(3.986004415e14, 6378136.3, 4));
    }

    @Test
    void giaRemovalIsLinearInTime() {
        ShCoefficients rate = new ShCoefficients(2);
        rate.setC(2, 0, 1e-11);
        rate.setS(2, 1, -2e-11);
        ShCoefficients x = new ShCoefficients(2);
        x.setC(2, 0, 5e-10);
        ShCoefficients y = GiaCorrection.remove(x, rate, 2010.5, 2000.0);
        assertEquals(5e-10 - 1e-11 * 10.5, y.c(2, 0), 1e-24);
        assertEquals(2e-11 * 10.5, y.s(2, 1), 1e-24);
        // На епосі t₀ поправка нульова; вхідні коефіцієнти не змінено.
        assertEquals(5e-10, GiaCorrection.remove(x, rate, 2000.0, 2000.0).c(2, 0), 0);
        assertEquals(5e-10, x.c(2, 0), 0);
    }

    @Test
    void meanFieldOverReferencePeriodAndAnomalies() {
        ReferencePeriod ref = new ReferencePeriod(2004.0, 2009.999);
        double[] t = {2003.5, 2004.04, 2006.5, 2009.96, 2010.04};
        List<ShCoefficients> xs = new java.util.ArrayList<>();
        for (double ti : t) {
            ShCoefficients c = new ShCoefficients(2);
            c.setC(2, 0, -4.84e-4 + 1e-10 * ti);
            c.setC(2, 2, 1e-12 * ti * ti);
            xs.add(c);
        }
        ShCoefficients mean = MeanField.of(xs, t, ref);
        double expected = -4.84e-4 + 1e-10 * (2004.04 + 2006.5 + 2009.96) / 3;
        assertEquals(expected, mean.c(2, 0), 1e-18);
        List<ShCoefficients> anomalies = MeanField.anomalies(xs, mean);
        double sum = 0;
        for (int k = 1; k <= 3; k++) {
            sum += anomalies.get(k).c(2, 0);
        }
        assertEquals(0.0, sum, 1e-18);
        assertEquals(1e-10 * (2003.5 - (2004.04 + 2006.5 + 2009.96) / 3), anomalies.get(0).c(2, 0), 1e-18);
    }

    @Test
    void referencePeriodBoundsAreInclusive() {
        ReferencePeriod ref = new ReferencePeriod(2004.0, 2009.999);
        assertEquals(true, ref.contains(2004.0));
        assertEquals(true, ref.contains(2009.999));
        assertEquals(false, ref.contains(2010.0));
        assertThrows(IllegalArgumentException.class, () -> new ReferencePeriod(2010, 2004));
    }

    @Test
    void emptyReferencePeriodIsError() {
        ShCoefficients c = new ShCoefficients(2);
        assertThrows(IllegalArgumentException.class,
                () -> MeanField.of(List.of(c), new double[] {2015.0}, new ReferencePeriod(2004.0, 2009.999)));
    }
}
