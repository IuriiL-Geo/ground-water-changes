package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** Тести переведення дат у десяткові роки і MJD у дати. */
class DecimalYearTest {

    private static final double TOL = 1e-12;

    @Test
    void startOfYearIsInteger() {
        assertEquals(2026.0, DecimalYear.of(LocalDateTime.of(2026, 1, 1, 0, 0)), TOL);
        assertEquals(2002.0, DecimalYear.of(LocalDateTime.of(2002, 1, 1, 0, 0)), TOL);
    }

    @Test
    void midpointOfOctober2026() {
        // 1 жовтня — 1 листопада 2026: середина 16 жовтня 12:00; від 1 січня 288,5 доби.
        LocalDateTime a = LocalDateTime.of(2026, 10, 1, 0, 0);
        LocalDateTime b = LocalDateTime.of(2026, 11, 1, 0, 0);
        assertEquals(LocalDateTime.of(2026, 10, 16, 12, 0), DecimalYear.midpoint(a, b));
        assertEquals(2026.0 + 288.5 / 365.0, DecimalYear.of(DecimalYear.midpoint(a, b)), TOL);
    }

    @Test
    void leapYearHas366Days() {
        // 2024 — високосний: 1 березня — 60 повних діб від початку року.
        assertEquals(2024.0 + 60.0 / 366.0, DecimalYear.of(LocalDateTime.of(2024, 3, 1, 0, 0)), TOL);
        assertEquals(2024.0 + 365.5 / 366.0, DecimalYear.of(LocalDateTime.of(2024, 12, 31, 12, 0)), TOL);
    }

    @Test
    void modifiedJulianDate() {
        // MJD 51544 = 2000-01-01 00:00; MJD 0 = 1858-11-17.
        assertEquals(LocalDateTime.of(2000, 1, 1, 0, 0), DecimalYear.fromMjd(51544.0));
        assertEquals(LocalDateTime.of(1858, 11, 17, 0, 0), DecimalYear.fromMjd(0.0));
        assertEquals(LocalDateTime.of(2000, 1, 1, 12, 0), DecimalYear.fromMjd(51544.5));
        // Перший запис TN-14: MJD 52368 = 2002-04-04.
        assertEquals(LocalDateTime.of(2002, 4, 4, 0, 0), DecimalYear.fromMjd(52368.0));
    }
}
