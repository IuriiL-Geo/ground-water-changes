package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Відхилення ряду від моделі «до події» (зсув, тренд, річна і піврічна гармоніки за 2018-06…2023-05),
 * продовженої на місяці після знищення греблі Каховської ГЕС.
 */
class Kakhovka2023Test {

    /** Місяці 2002-04…2026-10 без перерви 2017-07…2018-05 між GRACE і GRACE-FO. */
    private static List<YearMonth> axis() {
        List<YearMonth> out = new ArrayList<>();
        for (YearMonth m = YearMonth.of(2002, 4); !m.isAfter(YearMonth.of(2026, 10)); m = m.plusMonths(1)) {
            if (m.isBefore(YearMonth.of(2017, 7)) || m.isAfter(YearMonth.of(2018, 5))) {
                out.add(m);
            }
        }
        return out;
    }

    /** Синтетичний ряд: зсув, тренд, гармоніки і сходинка −step від червня 2023 р. */
    private static double[] series(List<YearMonth> ms, double step) {
        double[] y = new double[ms.size()];
        for (int k = 0; k < y.length; k++) {
            double t = ModelStorage.midMonth(ms.get(k));
            y[k] = 12 - 8.5 * (t - 2015) + 40 * Math.cos(2 * Math.PI * (t - 0.3)) + 7 * Math.sin(4 * Math.PI * t)
                    - (ms.get(k).isBefore(YearMonth.of(2023, 6)) ? 0 : step);
        }
        return y;
    }

    @Test
    void stepAfterEventIsRecovered() {
        List<YearMonth> ms = axis();
        Kakhovka2023.Departure d = Kakhovka2023.departure(ms, series(ms, 25.0));
        for (int k = 0; k < ms.size(); k++) {
            YearMonth m = ms.get(k);
            if (m.isBefore(Kakhovka2023.FIT_START)) {
                assertTrue(Double.isNaN(d.departure()[k]), "до вікна моделі — NaN");
            } else if (m.isBefore(Kakhovka2023.EVENT_MONTH)) {
                assertEquals(0.0, d.departure()[k], 1e-9);
            } else {
                assertEquals(-25.0, d.departure()[k], 1e-9);
            }
        }
        assertEquals(0.0, d.residualSd(), 1e-9);
        assertEquals(60, d.fitMonths());
        assertEquals(-25.0, Kakhovka2023.mean(ms, d.departure(), YearMonth.of(2023, 7), YearMonth.of(2024, 6)), 1e-9);
    }

    @Test
    void controlWithoutStepGivesZeroWithinNoise() {
        List<YearMonth> ms = axis();
        double[] y = series(ms, 0.0);
        Random rnd = new Random(7);
        for (int k = 0; k < y.length; k++) {
            y[k] += 5 * rnd.nextGaussian();
        }
        Kakhovka2023.Departure d = Kakhovka2023.departure(ms, y);
        double after = Kakhovka2023.mean(ms, d.departure(), YearMonth.of(2023, 7), YearMonth.of(2026, 10));
        // Середнє 40 місяців шуму σ = 5 мм плюс похибка продовженого тренду — кілька мм.
        assertEquals(0.0, after, 6.0);
        assertEquals(5.0, d.residualSd(), 1.5);
    }

    @Test
    void missingMonthsAreSkipped() {
        List<YearMonth> ms = axis();
        double[] y = series(ms, 10.0);
        int i = ms.indexOf(YearMonth.of(2020, 3));
        int j = ms.indexOf(YearMonth.of(2024, 1));
        y[i] = Double.NaN;
        y[j] = Double.NaN;
        Kakhovka2023.Departure d = Kakhovka2023.departure(ms, y);
        assertEquals(59, d.fitMonths());
        assertTrue(Double.isNaN(d.departure()[j]));
        assertEquals(-10.0, Kakhovka2023.mean(ms, d.departure(), YearMonth.of(2023, 7), YearMonth.of(2024, 6)), 1e-9);
    }

    @Test
    void requiresEnoughMonthsBeforeEvent() {
        List<YearMonth> ms = new ArrayList<>();
        for (YearMonth m = YearMonth.of(2022, 1); !m.isAfter(YearMonth.of(2024, 1)); m = m.plusMonths(1)) {
            ms.add(m);
        }
        assertThrows(IllegalArgumentException.class, () -> Kakhovka2023.departure(ms, new double[ms.size()]));
    }

    @Test
    void seasonalChangeAnomalyRemovesCycleAndTrend() {
        List<YearMonth> ms = axis();
        // Сходинка −25 від червня 2023 р.: зміна «квітень–травень → липень–серпень» 2023 р. відрізняється
        // від тієї самої зміни інших років на −25 (тренд дає однаковий приріст щороку). Середини місяців
        // у різні роки зсуваються на частки доби (високосні роки), тож гармоніки повторюються з точністю ~0,02 мм.
        Kakhovka2023.ChangeAnomaly a = Kakhovka2023.changeAnomaly(ms, series(ms, 25.0));
        assertEquals(-25.0, a.anomaly(), 0.1);
        assertEquals(0.0, a.otherYearsSd(), 0.1);
        assertTrue(a.otherYears() >= 20, "років " + a.otherYears());
        // Після 2023 р. сходинка не змінює сезонну зміну.
        Kakhovka2023.ChangeAnomaly c = Kakhovka2023.changeAnomaly(ms, series(ms, 0.0));
        assertEquals(0.0, c.anomaly(), 0.1);
    }
}
