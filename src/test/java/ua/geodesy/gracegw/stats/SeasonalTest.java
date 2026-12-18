package ua.geodesy.gracegw.stats;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Вилучення середнього сезонного ходу (кліматології календарних місяців). */
class SeasonalTest {

    @Test
    void removesCalendarMonthMeansLeavingInterannualSignal() {
        List<YearMonth> m = new ArrayList<>();
        int n = 96;
        double[] y = new double[n];
        double[] step = new double[n];
        for (int k = 0; k < n; k++) {
            YearMonth ym = YearMonth.of(2004, 1).plusMonths(k);
            m.add(ym);
            step[k] = ym.getYear() >= 2008 ? 10.0 : 0.0;   // міжрічний сигнал: сходинка
            y[k] = 30 * Math.cos(2 * Math.PI * (ym.getMonthValue() - 4) / 12.0) + step[k];
        }
        y[5] = Double.NaN;
        double[] a = Seasonal.removeClimatology(m, y);
        assertTrue(Double.isNaN(a[5]));
        for (int k = 0; k < n; k++) {
            if (k != 5) {
                // Без сезонного ходу лишається сходинка мінус її середнє в календарному місяці: 5, а для
                // червня (червень 2004 р. — NaN) середнє 7 значень, з них 4 по 10: 40/7.
                double mean = m.get(k).getMonthValue() == 6 ? 40.0 / 7.0 : 5.0;
                assertEquals(step[k] - mean, a[k], 1e-9, "місяць " + m.get(k));
            }
        }
    }

    @Test
    void calendarMonthWithoutDataStaysNaN() {
        List<YearMonth> m = List.of(YearMonth.of(2005, 1), YearMonth.of(2005, 2), YearMonth.of(2006, 1));
        double[] a = Seasonal.removeClimatology(m, new double[] {1, Double.NaN, 3});
        assertEquals(-1.0, a[0], 0.0);
        assertTrue(Double.isNaN(a[1]));
        assertEquals(1.0, a[2], 0.0);
    }

    @Test
    void removesLinearTrendIgnoringGaps() {
        double[] t = new double[40];
        double[] y = new double[40];
        double[] wiggle = new double[40];
        for (int k = 0; k < t.length; k++) {
            t[k] = 2004 + k / 12.0;
            wiggle[k] = (k % 2 == 0 ? 1 : -1);   // знакозмінний залишок: ортогональний до зсуву і майже до тренду
            y[k] = 5 - 3 * (t[k] - 2004) + wiggle[k];
        }
        y[7] = Double.NaN;
        y[8] = Double.NaN;
        double[] r = Seasonal.removeTrend(t, y);
        assertTrue(Double.isNaN(r[7]) && Double.isNaN(r[8]));
        double mean = 0;
        double slope = 0;
        double tm = 0;
        int n = 0;
        for (int k = 0; k < t.length; k++) {
            if (!Double.isNaN(r[k])) {
                tm += t[k];
                n++;
            }
        }
        tm /= n;
        for (int k = 0; k < t.length; k++) {
            if (!Double.isNaN(r[k])) {
                mean += r[k];
                slope += r[k] * (t[k] - tm);
                assertEquals(wiggle[k], r[k], 0.1, "залишок " + k);
            }
        }
        // залишки МНК ортогональні до сталої і до часу
        assertEquals(0.0, mean, 1e-9);
        assertEquals(0.0, slope, 1e-9);
    }

    @Test
    void trendNeedsTwoValues() {
        double[] r = Seasonal.removeTrend(new double[] {1, 2}, new double[] {3, Double.NaN});
        assertTrue(Double.isNaN(r[0]) && Double.isNaN(r[1]));
    }
}
