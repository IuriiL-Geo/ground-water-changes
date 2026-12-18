package ua.geodesy.gracegw.gnss;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.io.DecimalYear;

/** Очищення щодобового ряду висот і місячні середні. */
class StationSeriesTest {

    private static final LocalDate MJD0 = LocalDate.of(1858, 11, 17);

    private static double mjd(LocalDate d) {
        return ChronoUnit.DAYS.between(MJD0, d);
    }

    @Test
    void removesStepAndOutliersButKeepsTrendAndSeason() {
        Random rnd = new Random(7L);
        LocalDate first = LocalDate.of(2008, 1, 1);
        int n = 8 * 365;
        double[] mjd = new double[n];
        double[] up = new double[n];
        double[] sig = new double[n];
        LocalDate stepDay = LocalDate.of(2012, 3, 10);
        double tStep = DecimalYear.of(stepDay.atStartOfDay());
        for (int i = 0; i < n; i++) {
            LocalDate d = first.plusDays(i);
            mjd[i] = mjd(d);
            double t = DecimalYear.of(d.atTime(12, 0));
            double mm = 1.0 * (t - 2012) + 4.0 * Math.cos(2 * Math.PI * (t - 0.4)) + 2.0 * rnd.nextGaussian()
                    + (t >= tStep ? -8.0 : 0.0);
            up[i] = 150.0 + mm / 1000.0;
            sig[i] = 0.003;
        }
        int[] bad = {100, 900, 1500, 2000, 2800};
        for (int k : bad) {
            up[k] += 0.050;
        }
        StationSeries.Cleaned c = StationSeries.clean("TEST", mjd, up, sig,
                List.of(stepDay, stepDay, LocalDate.of(2001, 1, 1)), 2012.0);
        assertTrue(c.outliers() >= bad.length, "вилучено " + c.outliers());
        for (int k : bad) {
            assertTrue(Double.isNaN(c.upMm()[k]), "викид " + k);
        }
        assertEquals(1, c.stepEpochs().length, "дублікати і стрибки поза рядом відкинуто");
        assertEquals(-8.0, c.stepSizes()[0], 0.3);
        assertEquals(1.0, c.fit().trend(), 0.1);
        assertEquals(4.0, c.fit().annual().amplitude(), 0.2);
        assertEquals(3.0, c.sigmaMm()[0], 1e-12);
        // після віднімання стрибка середні за місяць до і після нього майже однакові (з поправкою на тренд і сезон)
        double before = 0;
        double after = 0;
        int nb = 0;
        int na = 0;
        for (int i = 0; i < n; i++) {
            if (Double.isNaN(c.upMm()[i])) {
                continue;
            }
            double resid = c.upMm()[i] - c.fit().offset() - c.fit().trend() * (c.t()[i] - 2012.0)
                    - c.fit().seasonal(c.t()[i]);
            if (c.t()[i] < tStep && c.t()[i] > tStep - 0.5) {
                before += resid;
                nb++;
            } else if (c.t()[i] >= tStep && c.t()[i] < tStep + 0.5) {
                after += resid;
                na++;
            }
        }
        assertEquals(before / nb, after / na, 0.6);
    }

    @Test
    void mergesCloseStepsWithinSeries() {
        double[] t = StationSeries.stepEpochs(List.of(LocalDate.of(2015, 6, 1), LocalDate.of(2010, 1, 1),
                LocalDate.of(2015, 6, 20), LocalDate.of(2010, 1, 1), LocalDate.of(2030, 1, 1)), 2005.0, 2020.0);
        assertArrayEquals(new double[] {DecimalYear.of(LocalDate.of(2010, 1, 1).atStartOfDay()),
                DecimalYear.of(LocalDate.of(2015, 6, 1).atStartOfDay())}, t, 1e-12);
    }

    @Test
    void monthlyMeansNeedEnoughDays() {
        LocalDate first = LocalDate.of(2020, 1, 1);
        double[] mjd = new double[31 + 10 + 31];
        double[] y = new double[mjd.length];
        int k = 0;
        for (int d = 0; d < 31; d++) {
            mjd[k] = mjd(first.plusDays(d));
            y[k++] = 2.0;
        }
        for (int d = 0; d < 10; d++) {
            mjd[k] = mjd(LocalDate.of(2020, 2, 1).plusDays(d));
            y[k++] = 100.0;
        }
        for (int d = 0; d < 31; d++) {
            mjd[k] = mjd(LocalDate.of(2020, 3, 1).plusDays(d));
            y[k++] = d % 2 == 0 ? 4.0 : Double.NaN;
        }
        StationSeries.Monthly m = StationSeries.monthly(mjd, y, 15);
        assertEquals(List.of(YearMonth.of(2020, 1), YearMonth.of(2020, 2), YearMonth.of(2020, 3)), m.months());
        assertEquals(2.0, m.mm()[0], 1e-12);
        assertTrue(Double.isNaN(m.mm()[1]), "10 діб — замало");
        assertEquals(4.0, m.mm()[2], 1e-12);
        assertArrayEquals(new int[] {31, 10, 16}, m.days());
    }
}
