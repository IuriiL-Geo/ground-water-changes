package ua.geodesy.gracegw.io;

import static ua.geodesy.gracegw.io.IoConstants.MJD_EPOCH;
import static ua.geodesy.gracegw.io.IoConstants.SECONDS_PER_DAY;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Час у проєкті: десятковий рік y + (t − 1 січня y)/(тривалість року y), з урахуванням високосних
 * років (тривалість 365 або 366 діб). Усі дати — UTC, без часових поясів.
 */
public final class DecimalYear {

    private DecimalYear() {
    }

    /** Десятковий рік моменту t. */
    public static double of(LocalDateTime t) {
        int y = t.getYear();
        LocalDateTime start = LocalDateTime.of(y, 1, 1, 0, 0);
        LocalDateTime next = start.plusYears(1);
        double elapsed = seconds(Duration.between(start, t));
        double length = seconds(Duration.between(start, next));
        return y + elapsed / length;
    }

    /** Середина інтервалу [a, b]. */
    public static LocalDateTime midpoint(LocalDateTime a, LocalDateTime b) {
        return a.plus(Duration.between(a, b).dividedBy(2));
    }

    /** Дата й час за модифікованою юліанською датою (MJD 0 = 1858-11-17 00:00). */
    public static LocalDateTime fromMjd(double mjd) {
        long whole = (long) Math.floor(mjd);
        long nanos = Math.round((mjd - whole) * SECONDS_PER_DAY * 1e9);
        return MJD_EPOCH.plusDays(whole).plusNanos(nanos);
    }

    private static double seconds(Duration d) {
        return d.getSeconds() + d.getNano() * 1e-9;
    }
}
