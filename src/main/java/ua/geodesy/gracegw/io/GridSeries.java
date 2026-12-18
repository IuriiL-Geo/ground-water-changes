package ua.geodesy.gracegw.io;

import java.time.LocalDateTime;
import java.util.Objects;
import ua.geodesy.gracegw.sh.GeographicGrid;

/**
 * Поле або ряд полів на регулярній сітці з реєстрацією за клітинками: те, що читається з
 * netCDF (маскони, GLDAS) і записується в netCDF-3 для GMT.
 *
 * <p>Значення — {@code values[k][i][j]}: k — момент часу, i — широта (з півдня на північ),
 * j — довгота. NaN дозволено (пропуски, океан).
 *
 * <p>Час: {@code time[k]} — середина інтервалу осереднення; {@code start[k]}, {@code end[k]} — його межі
 * (обидва масиви null, якщо межі невідомі). Для статичного поля (тренд, амплітуда, коефіцієнт
 * підсилення) {@code time == null} і {@code values.length == 1}.
 *
 * @param name імʼя змінної netCDF (латиницею, наприклад {@code ewh})
 * @param units одиниці (наприклад {@code mm})
 * @param longName опис змінної
 */
public record GridSeries(String name, String units, String longName, GeographicGrid grid,
        LocalDateTime[] time, LocalDateTime[] start, LocalDateTime[] end, double[][][] values) {

    public GridSeries {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(units, "units");
        Objects.requireNonNull(longName, "longName");
        Objects.requireNonNull(grid, "grid");
        Objects.requireNonNull(values, "values");
        if (grid.isGaussLegendre()) {
            throw new IllegalArgumentException("Потрібна регулярна сітка, а не сітка Гауса–Лежандра");
        }
        if ((start == null) != (end == null)) {
            throw new IllegalArgumentException("Межі інтервалів задаються обидві або жодна");
        }
        if (time == null) {
            if (start != null) {
                throw new IllegalArgumentException("Статичне поле не має меж інтервалів");
            }
            if (values.length != 1) {
                throw new IllegalArgumentException("Статичне поле має один шар, а не " + values.length);
            }
        } else {
            if (time.length != values.length) {
                throw new IllegalArgumentException(
                        "Моментів часу " + time.length + ", а шарів значень " + values.length);
            }
            if (start != null && (start.length != time.length || end.length != time.length)) {
                throw new IllegalArgumentException("Кількість меж інтервалів не збігається з кількістю моментів");
            }
            for (int k = 0; k < time.length; k++) {
                Objects.requireNonNull(time[k], "time");
                if (start != null && !start[k].isBefore(end[k])) {
                    throw new IllegalArgumentException("Інтервал " + k + ": початок не раніше кінця");
                }
            }
        }
        for (int k = 0; k < values.length; k++) {
            checkShape(grid, values[k], k);
        }
    }

    private static void checkShape(GeographicGrid grid, double[][] v, int k) {
        if (v.length != grid.nlat()) {
            throw new IllegalArgumentException(
                    "Шар " + k + ": рядків має бути " + grid.nlat() + ", а не " + v.length);
        }
        for (int i = 0; i < v.length; i++) {
            if (v[i].length != grid.nlon()) {
                throw new IllegalArgumentException("Шар " + k + ", рядок " + i + ": стовпців має бути "
                        + grid.nlon() + ", а не " + v[i].length);
            }
        }
    }

    /** Статичне поле (без часу). */
    public static GridSeries ofField(String name, String units, String longName, GeographicGrid grid,
            double[][] values) {
        return new GridSeries(name, units, longName, grid, null, null, null, new double[][][] {values});
    }

    /** Ряд полів із відомими інтервалами осереднення; моменти — середини інтервалів. */
    public static GridSeries ofIntervals(String name, String units, String longName, GeographicGrid grid,
            LocalDateTime[] start, LocalDateTime[] end, double[][][] values) {
        if (start.length != end.length) {
            throw new IllegalArgumentException("Кількість початків і кінців інтервалів різна");
        }
        LocalDateTime[] mid = new LocalDateTime[start.length];
        for (int k = 0; k < mid.length; k++) {
            mid[k] = DecimalYear.midpoint(start[k], end[k]);
        }
        return new GridSeries(name, units, longName, grid, mid, start, end, values);
    }

    /** Ряд полів із відомими лише моментами часу. */
    public static GridSeries ofTimes(String name, String units, String longName, GeographicGrid grid,
            LocalDateTime[] time, double[][][] values) {
        return new GridSeries(name, units, longName, grid, time, null, null, values);
    }

    /** Чи є в поля вимір часу. */
    public boolean hasTime() {
        return time != null;
    }

    /** Чи відомі межі інтервалів осереднення. */
    public boolean hasBounds() {
        return start != null;
    }

    /** Кількість шарів (моментів часу; 1 для статичного поля). */
    public int size() {
        return values.length;
    }

    /** Десятковий рік k-го моменту (середини інтервалу). */
    public double decimalYear(int k) {
        if (time == null) {
            throw new IllegalStateException("Статичне поле не має часу");
        }
        return DecimalYear.of(time[k]);
    }
}
