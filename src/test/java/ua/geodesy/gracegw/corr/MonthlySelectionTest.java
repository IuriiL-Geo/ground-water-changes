package ua.geodesy.gracegw.corr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.MonthlySelection.Month;
import ua.geodesy.gracegw.corr.MonthlySelection.OverlapPolicy;

/** Призначення розв'язків календарним місяцям і розв'язання конфліктів (справжні інтервали 2011–2017 рр.). */
class MonthlySelectionTest {

    record Iv(String name, LocalDateTime start, LocalDateTime end) {
    }

    private static Iv iv(String name, int y1, int m1, int d1, int y2, int m2, int d2) {
        return new Iv(name, LocalDateTime.of(y1, m1, d1, 0, 0), LocalDateTime.of(y2, m2, d2, 0, 0));
    }

    private static List<Month<Iv>> assign(List<Iv> items, OverlapPolicy policy) {
        return MonthlySelection.assign(items, Iv::start, Iv::end, Iv::name, policy);
    }

    private static YearMonth ym(int y, int m) {
        return YearMonth.of(y, m);
    }

    @Test
    void ordinaryMonthsByMidpoint() {
        // Короткі перекриття на межах (2017 р.) не заважають: середини в різних місяцях.
        var r = assign(List.of(iv("a", 2017, 3, 17, 2017, 4, 15), iv("b", 2017, 4, 10, 2017, 5, 9),
                iv("c", 2017, 5, 3, 2017, 5, 23)), OverlapPolicy.LARGEST_OVERLAP);
        assertEquals(List.of(ym(2017, 3), ym(2017, 4), ym(2017, 5)), r.stream().map(Month::month).toList());
        assertTrue(r.stream().allMatch(m -> m.solutions().size() == 1 && m.note().isEmpty()));
    }

    @Test
    void csrOctober2011ShiftsToEmptyNovember() {
        var r = assign(List.of(iv("sep", 2011, 9, 1, 2011, 10, 1), iv("oct", 2011, 10, 1, 2011, 11, 1),
                iv("nov", 2011, 10, 16, 2011, 11, 16), iv("jan", 2012, 1, 1, 2012, 2, 1)),
                OverlapPolicy.LARGEST_OVERLAP);
        assertEquals(List.of(ym(2011, 9), ym(2011, 10), ym(2011, 11), ym(2012, 1)),
                r.stream().map(Month::month).toList());
        assertEquals("nov", r.get(2).solutions().get(0).name());
        assertTrue(r.get(2).note().contains("2011-11"), r.get(2).note());
    }

    @Test
    void jplJanuary2012ShiftsToEmptyDecember() {
        var r = assign(List.of(iv("nov", 2011, 11, 1, 2011, 12, 1), iv("dec", 2011, 12, 17, 2012, 1, 16),
                iv("jan", 2012, 1, 1, 2012, 2, 1), iv("feb", 2012, 2, 1, 2012, 3, 1)),
                OverlapPolicy.LARGEST_OVERLAP);
        assertEquals(List.of(ym(2011, 11), ym(2011, 12), ym(2012, 1), ym(2012, 2)),
                r.stream().map(Month::month).toList());
        assertEquals("dec", r.get(1).solutions().get(0).name());
    }

    @Test
    void bothNeighboursOccupiedLargestOverlap() {
        List<Iv> items = new ArrayList<>(List.of(iv("mar", 2015, 3, 1, 2015, 4, 1), iv("apr", 2015, 4, 1, 2015, 5, 1),
                iv("apr2", 2015, 4, 12, 2015, 5, 12), iv("may", 2015, 5, 15, 2015, 6, 1)));
        // «may» має середину 23 травня, тож травень зайнятий; «apr2» лишається в квітні разом з «apr».
        var r = assign(items, OverlapPolicy.LARGEST_OVERLAP);
        assertEquals(List.of(ym(2015, 3), ym(2015, 4), ym(2015, 5)), r.stream().map(Month::month).toList());
        Month<Iv> april = r.get(1);
        assertEquals(List.of("apr"), april.solutions().stream().map(Iv::name).toList());
        assertTrue(april.note().contains("apr2"), april.note());
        var avg = assign(items, OverlapPolicy.AVERAGE);
        assertEquals(List.of("apr", "apr2"), avg.get(1).solutions().stream().map(Iv::name).toList());
    }

    @Test
    void largestOverlapTieGoesToLongerInterval() {
        var r = assign(List.of(iv("feb", 2010, 2, 1, 2010, 3, 1), iv("short", 2010, 3, 10, 2010, 3, 20),
                iv("long", 2010, 3, 5, 2010, 3, 25), iv("apr", 2010, 4, 1, 2010, 5, 1)),
                OverlapPolicy.LARGEST_OVERLAP);
        assertEquals(List.of("long"), r.get(1).solutions().stream().map(Iv::name).toList());
    }

    @Test
    void outputIsSortedByMonth() {
        var r = assign(List.of(iv("b", 2010, 2, 1, 2010, 3, 1), iv("a", 2010, 1, 1, 2010, 2, 1)),
                OverlapPolicy.LARGEST_OVERLAP);
        assertEquals(List.of(ym(2010, 1), ym(2010, 2)), r.stream().map(Month::month).toList());
    }
}
