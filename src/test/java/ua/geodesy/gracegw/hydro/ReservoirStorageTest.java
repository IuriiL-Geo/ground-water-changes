package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.io.DahitiReader.Level;

/** Місячні ряди зміни об'єму водосховища з рівнів DAHITI на синтетичних рядах. */
class ReservoirStorageTest {

    private static final double AREA = 1000.0;   // км²
    private static final YearMonth CLIM_END = YearMonth.of(2022, 1);

    private static List<YearMonth> months(YearMonth from, YearMonth to) {
        List<YearMonth> out = new ArrayList<>();
        for (YearMonth m = from; !m.isAfter(to); m = m.plusMonths(1)) {
            out.add(m);
        }
        return out;
    }

    private static Level at(int y, int mo, int d, double h) {
        return new Level(LocalDateTime.of(y, mo, d, 12, 0), h, 0.01);
    }

    /** Сезонний рівень: 10 м + 0,5·cos(2π(місяць − 1)/12). */
    private static double seasonal(YearMonth m) {
        return 10.0 + 0.5 * Math.cos(2 * Math.PI * (m.getMonthValue() - 1) / 12.0);
    }

    private static List<Level> seasonalLevels(YearMonth from, YearMonth to) {
        List<Level> out = new ArrayList<>();
        for (YearMonth m : months(from, to)) {
            out.add(at(m.getYear(), m.getMonthValue(), 15, seasonal(m)));
        }
        return out;
    }

    @Test
    void monthlyMeanOfIrregularObservations() {
        List<Level> obs = List.of(at(2020, 1, 3, 1.0), at(2020, 1, 20, 3.0), at(2020, 1, 28, 5.0),
                at(2020, 3, 1, 7.0));
        var m = ReservoirStorage.monthlyLevels(obs, null);
        assertEquals(2, m.size());
        assertEquals(3.0, m.get(YearMonth.of(2020, 1)), 1e-12);
        assertEquals(7.0, m.get(YearMonth.of(2020, 3)), 1e-12);
    }

    @Test
    void volumeIsAreaTimesLevelChange() {
        // Рівень 10 м, у березні 2020 — 10,4 м: ΔV = A·Δh = 1000 км² · 0,4 м = 0,4 км³ відносно середнього.
        List<Level> obs = new ArrayList<>();
        List<YearMonth> ms = months(YearMonth.of(2019, 1), YearMonth.of(2021, 12));
        for (YearMonth m : ms) {
            obs.add(at(m.getYear(), m.getMonthValue(), 10, m.equals(YearMonth.of(2020, 3)) ? 10.4 : 10.0));
        }
        ReservoirStorage.Series s = ReservoirStorage.build(obs, AREA, ms, CLIM_END, null);
        double mean = 0.4 / ms.size();   // опорний рівень — середній за 2019–2021
        assertEquals(0.4 - mean, s.volume()[ms.indexOf(YearMonth.of(2020, 3))], 1e-12);
        assertEquals(-mean, s.volume()[0], 1e-12);
        for (ReservoirStorage.Flag f : s.flags()) {
            assertEquals(ReservoirStorage.Flag.OBSERVED, f);
        }
    }

    @Test
    void shortGapsAreInterpolatedLongGapsFilledWithClimatology() {
        List<YearMonth> ms = months(YearMonth.of(2012, 1), YearMonth.of(2021, 12));
        List<Level> obs = new ArrayList<>(seasonalLevels(YearMonth.of(2012, 1), YearMonth.of(2021, 12)));
        // Пропуск двох місяців (квітень–травень 2015) і трьох (червень–серпень 2018).
        obs.removeIf(l -> {
            YearMonth m = YearMonth.from(l.time());
            return m.equals(YearMonth.of(2015, 4)) || m.equals(YearMonth.of(2015, 5))
                    || !m.isBefore(YearMonth.of(2018, 6)) && !m.isAfter(YearMonth.of(2018, 8));
        });
        ReservoirStorage.Series s = ReservoirStorage.build(obs, AREA, ms, CLIM_END, null);
        int apr = ms.indexOf(YearMonth.of(2015, 4));
        int may = ms.indexOf(YearMonth.of(2015, 5));
        assertEquals(ReservoirStorage.Flag.INTERPOLATED, s.flags()[apr]);
        assertEquals(ReservoirStorage.Flag.INTERPOLATED, s.flags()[may]);
        // Лінійна інтерполяція між березнем і червнем.
        double mar = s.volume()[apr - 1];
        double jun = s.volume()[may + 1];
        assertEquals(mar + (jun - mar) / 3, s.volume()[apr], 1e-12);
        int jul = ms.indexOf(YearMonth.of(2018, 7));
        assertEquals(ReservoirStorage.Flag.CLIMATOLOGY, s.flags()[jul]);
        // Ряд суто сезонний: кліматологія відтворює його точно.
        double ref = 10.0;   // середній рівень сезонного ряду за повні роки
        assertEquals(AREA * (seasonal(YearMonth.of(2018, 7)) - ref) * 1e-3, s.volume()[jul], 1e-9);
    }

    @Test
    void monthsBeforeSeriesStartGetMeanSeasonalCycle() {
        List<YearMonth> ms = months(YearMonth.of(2002, 4), YearMonth.of(2021, 12));
        List<Level> obs = seasonalLevels(YearMonth.of(2016, 1), YearMonth.of(2021, 12));
        ReservoirStorage.Series s = ReservoirStorage.build(obs, AREA, ms, CLIM_END, null);
        int i = ms.indexOf(YearMonth.of(2005, 2));
        assertEquals(ReservoirStorage.Flag.CLIMATOLOGY, s.flags()[i]);
        assertEquals(AREA * (seasonal(YearMonth.of(2005, 2)) - 10.0) * 1e-3, s.volume()[i], 1e-9);
        // Середнє за повні роки кліматології — нуль.
        double sum = 0;
        for (int k = ms.indexOf(YearMonth.of(2004, 1)); k < ms.indexOf(YearMonth.of(2010, 1)); k++) {
            sum += s.volume()[k];
        }
        assertEquals(0.0, sum / 72, 1e-12);
    }

    @Test
    void climatologyUsesOnlyYearsBeforeLimit() {
        // Після 2022 р. рівень на 2 м вищий: кліматологію й опорний рівень це не змінює.
        List<YearMonth> ms = months(YearMonth.of(2010, 1), YearMonth.of(2024, 12));
        List<Level> obs = new ArrayList<>(seasonalLevels(YearMonth.of(2016, 1), YearMonth.of(2021, 12)));
        for (YearMonth m : months(YearMonth.of(2022, 1), YearMonth.of(2024, 12))) {
            obs.add(at(m.getYear(), m.getMonthValue(), 15, seasonal(m) + 2.0));
        }
        ReservoirStorage.Series s = ReservoirStorage.build(obs, AREA, ms, CLIM_END, null);
        assertEquals(AREA * (seasonal(YearMonth.of(2010, 5)) - 10.0) * 1e-3,
                s.volume()[ms.indexOf(YearMonth.of(2010, 5))], 1e-9);
        assertEquals(AREA * (seasonal(YearMonth.of(2023, 5)) + 2.0 - 10.0) * 1e-3,
                s.volume()[ms.indexOf(YearMonth.of(2023, 5))], 1e-9);
    }

    @Test
    void drainageReplacesVolumeByResidualFromEventDay() {
        // Рівень сталий і дорівнює НПР 10 м; об'єм за НПР 18 км³; подія 6 червня 2023 р., залишок 1 км³.
        List<YearMonth> ms = months(YearMonth.of(2016, 1), YearMonth.of(2024, 12));
        List<Level> obs = new ArrayList<>();
        for (YearMonth m : ms) {
            obs.add(at(m.getYear(), m.getMonthValue(), 1, 10.0));
        }
        // Після події альтиметрія бачить русло — ці виміри не використовуються.
        obs.add(at(2023, 7, 10, 2.0));
        var drain = new ReservoirStorage.Drainage(LocalDate.of(2023, 6, 6), 18.0, 10.0, 1.0);
        ReservoirStorage.Series s = ReservoirStorage.build(obs, AREA, ms, CLIM_END, drain);
        int may = ms.indexOf(YearMonth.of(2023, 5));
        int jun = may + 1;
        assertEquals(0.0, s.volume()[may], 1e-12);
        assertEquals(ReservoirStorage.Flag.OBSERVED, s.flags()[may]);
        // Червень: 5 днів до події з повним об'ємом і 25 днів із залишком.
        assertEquals(25.0 / 30.0 * (1.0 - 18.0), s.volume()[jun], 1e-12);
        assertEquals(ReservoirStorage.Flag.DRAINED, s.flags()[jun]);
        for (int k = jun + 1; k < ms.size(); k++) {
            assertEquals(-17.0, s.volume()[k], 1e-12);
            assertEquals(ReservoirStorage.Flag.DRAINED, s.flags()[k]);
        }
    }

    @Test
    void requiresObservationsBeforeClimatologyLimit() {
        List<YearMonth> ms = months(YearMonth.of(2022, 1), YearMonth.of(2023, 12));
        List<Level> obs = seasonalLevels(YearMonth.of(2022, 1), YearMonth.of(2023, 12));
        assertThrows(IllegalArgumentException.class, () -> ReservoirStorage.build(obs, AREA, ms, CLIM_END, null));
    }
}
