package ua.geodesy.gracegw.io;

import static ua.geodesy.gracegw.io.IoConstants.CF_STANDARD_CALENDARS;
import static ua.geodesy.gracegw.io.IoConstants.COORDINATE_STEP_TOLERANCE;
import static ua.geodesy.gracegw.io.IoConstants.FLOAT_ULP_TOLERANCE;
import static ua.geodesy.gracegw.io.IoConstants.MM_PER_UNIT;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ucar.ma2.Array;
import ucar.ma2.DataType;
import ucar.ma2.Index;
import ucar.ma2.InvalidRangeException;
import ucar.nc2.Dimension;
import ucar.nc2.Variable;
import ucar.nc2.dataset.NetcdfDataset;
import ucar.nc2.dataset.NetcdfDatasets;
import ucar.nc2.time.CalendarDateUnit;

/**
 * Читання регулярних сіток із netCDF-3 і netCDF-4/HDF5 (маскони JPL і CSR, далі GLDAS, а також
 * файли {@link NetcdfGridWriter}) у {@link GridSeries}.
 *
 * <p>Підтримуються змінні з вимірами {@code (time, lat, lon)} або {@code (lat, lon)}, де lat і lon —
 * рівномірні координатні змінні з однаковим кроком (центри клітинок). Читається лише регіон: для
 * масконів 0,25° весь куб займав би ≈ 2 ГБ.
 *
 * <ul>
 *   <li>Широти у файлі можуть спадати — результат завжди з півдня на північ.</li>
 *   <li>Довготи у файлі — у будь-якій конвенції (0…360 чи −180…180); результат — у конвенції
 *       регіону, за зростанням. Регіон може перетинати межу конвенції файлу (тоді читаються дві
 *       частини).</li>
 *   <li>{@code _FillValue}, {@code missing_value}, {@code scale_factor}, {@code add_offset}
 *       застосовує NetCDF-Java ({@link NetcdfDatasets#openDataset}); пропуски — NaN.</li>
 *   <li>Атрибут одиниць шукається без урахування регістру (у масконах CSR — {@code Units}).</li>
 *   <li>Час — за CF (атрибут {@code units} «… since …»); якщо є {@code bounds}, момент — середина
 *       інтервалу осереднення, як для GSM.</li>
 * </ul>
 */
public final class NetcdfGridReader {

    /**
     * Регіон: клітинки, чиї центри лежать у межах (включно). Довготи — у бажаній конвенції
     * результату, {@code lonWest < lonEast ≤ lonWest + 360}.
     */
    public record Region(double latSouth, double latNorth, double lonWest, double lonEast) {
        public Region {
            if (!(latSouth < latNorth)) {
                throw new IllegalArgumentException("Потрібно latSouth < latNorth: " + latSouth + ", " + latNorth);
            }
            if (!(lonWest < lonEast && lonEast - lonWest <= 360.0)) {
                throw new IllegalArgumentException(
                        "Потрібно lonWest < lonEast ≤ lonWest + 360: " + lonWest + ", " + lonEast);
            }
        }
    }

    private NetcdfGridReader() {
    }

    /**
     * Читає еквівалентну водну товщу й переводить у мм за атрибутом {@code units} (m, cm, mm).
     *
     * @throws IOException якщо змінної немає, структура не підтримується або одиниці не є довжиною
     */
    public static GridSeries readEwh(Path file, String variable, Region region) throws IOException {
        return readImpl(file, variable, region, true);
    }

    /** Читає змінну без перерахунку одиниць (коефіцієнти підсилення, маски, тренди). */
    public static GridSeries read(Path file, String variable, Region region) throws IOException {
        return readImpl(file, variable, region, false);
    }

    private static GridSeries readImpl(Path file, String variable, Region region, boolean toMillimetres)
            throws IOException {
        try (NetcdfDataset nc = NetcdfDatasets.openDataset(file.toString())) {
            Variable v = nc.findVariable(variable);
            if (v == null) {
                throw new IOException(file + ": немає змінної " + variable);
            }
            int rank = v.getRank();
            if (rank != 2 && rank != 3) {
                throw new IOException(file + ": " + variable + " має вимірів " + rank + ", потрібно (lat, lon)"
                        + " або (time, lat, lon)");
            }
            Variable latVar = coordinate(nc, file, v.getDimension(rank - 2));
            Variable lonVar = coordinate(nc, file, v.getDimension(rank - 1));
            Axis lat = Axis.of(file, latVar);
            Axis lon = Axis.of(file, lonVar);
            if (Math.abs(lat.step - lon.step) > COORDINATE_STEP_TOLERANCE * lat.step) {
                throw new IOException(file + ": різні кроки за широтою (" + lat.step + ") і довготою ("
                        + lon.step + ")");
            }
            double step = lat.step;

            // Широти: неперервний діапазон індексів файлу з центрами в межах регіону.
            List<Integer> latIdx = new ArrayList<>();
            for (int i = 0; i < lat.n; i++) {
                double c = lat.center(i);
                if (c >= region.latSouth() && c <= region.latNorth()) {
                    latIdx.add(i);
                }
            }
            // Довготи: центр у конвенції регіону λ' = λW + ((λ − λW) mod 360).
            List<double[]> lonSel = new ArrayList<>();
            for (int j = 0; j < lon.n; j++) {
                double c = region.lonWest() + mod360(lon.center(j) - region.lonWest());
                if (c <= region.lonEast()) {
                    lonSel.add(new double[] {c, j});
                }
            }
            if (latIdx.isEmpty() || lonSel.isEmpty()) {
                throw new IllegalArgumentException(file + ": у регіоні " + region + " немає жодної клітинки");
            }
            lonSel.sort(Comparator.comparingDouble(a -> a[0]));
            int i0 = latIdx.get(0);
            int nlat = latIdx.size();
            int nlon = lonSel.size();

            double latS = lat.center(i0);
            double latN = lat.center(i0 + nlat - 1);
            double south = Math.min(latS, latN) - 0.5 * step;
            double west = lonSel.get(0)[0] - 0.5 * step;
            GeographicGrid grid = GeographicGrid.regular(south, south + nlat * step, west, west + nlon * step, step);

            double scale = 1.0;
            String units = v.attributes().findAttValueIgnoreCase("units", "");
            if (toMillimetres) {
                Double s = MM_PER_UNIT.get(units.strip().toLowerCase(Locale.ROOT));
                if (s == null) {
                    throw new IOException(file + ": " + variable + " має одиниці «" + units
                            + "», а потрібна довжина (m, cm, mm)");
                }
                scale = s;
                units = "mm";
            }

            int nt = rank == 3 ? v.getDimension(0).getLength() : 1;
            double[][][] out = new double[nt][nlat][nlon];
            boolean flipLat = lat.descending;
            // Читаємо неперервними відрізками довготи файлу (1 або 2 для регіону через межу конвенції).
            int col = 0;
            while (col < nlon) {
                int jStart = (int) lonSel.get(col)[1];
                int len = 1;
                while (col + len < nlon && (int) lonSel.get(col + len)[1] == jStart + len) {
                    len++;
                }
                int[] origin = rank == 3 ? new int[] {0, i0, jStart} : new int[] {i0, jStart};
                int[] shape = rank == 3 ? new int[] {nt, nlat, len} : new int[] {nlat, len};
                Array a;
                try {
                    a = v.read(origin, shape);
                } catch (InvalidRangeException e) {
                    throw new IllegalStateException("Внутрішня помилка вибору фрагмента", e);
                }
                Index ix = a.getIndex();
                for (int k = 0; k < nt; k++) {
                    for (int i = 0; i < nlat; i++) {
                        int row = flipLat ? nlat - 1 - i : i;
                        for (int j = 0; j < len; j++) {
                            if (rank == 3) {
                                ix.set(k, i, j);
                            } else {
                                ix.set(i, j);
                            }
                            out[k][row][col + j] = scale * a.getDouble(ix);
                        }
                    }
                }
                col += len;
            }

            String longName = v.findAttributeString("long_name", variable);
            if (rank == 2) {
                return GridSeries.ofField(variable, units, longName, grid, out[0]);
            }
            return withTime(nc, file, v.getDimension(0), variable, units, longName, grid, out);
        }
    }

    private static double mod360(double x) {
        double r = x % 360.0;
        return r < 0 ? r + 360.0 : r;
    }

    private static Variable coordinate(NetcdfDataset nc, Path file, Dimension d) throws IOException {
        Variable c = nc.findVariable(d.getShortName());
        if (c == null || c.getRank() != 1) {
            throw new IOException(file + ": немає координатної змінної для виміру " + d.getShortName());
        }
        return c;
    }

    private static GridSeries withTime(NetcdfDataset nc, Path file, Dimension timeDim, String name, String units,
            String longName, GeographicGrid grid, double[][][] values) throws IOException {
        Variable t = coordinate(nc, file, timeDim);
        CalendarDateUnit unit = timeUnit(file, t);
        double[] tv = (double[]) t.read().get1DJavaArray(DataType.DOUBLE);
        String boundsName = t.findAttributeString("bounds", null);
        if (boundsName != null) {
            Variable b = nc.findVariable(boundsName);
            if (b == null) {
                throw new IOException(file + ": немає змінної меж часу " + boundsName);
            }
            double[] bv = (double[]) b.read().get1DJavaArray(DataType.DOUBLE);
            if (bv.length != 2 * tv.length) {
                throw new IOException(file + ": " + boundsName + " має " + bv.length + " значень, потрібно "
                        + 2 * tv.length);
            }
            LocalDateTime[] start = new LocalDateTime[tv.length];
            LocalDateTime[] end = new LocalDateTime[tv.length];
            for (int k = 0; k < tv.length; k++) {
                start[k] = toDateTime(unit, bv[2 * k]);
                end[k] = toDateTime(unit, bv[2 * k + 1]);
            }
            return GridSeries.ofIntervals(name, units, longName, grid, start, end, values);
        }
        LocalDateTime[] time = new LocalDateTime[tv.length];
        for (int k = 0; k < tv.length; k++) {
            time[k] = toDateTime(unit, tv[k]);
        }
        return GridSeries.ofTimes(name, units, longName, grid, time, values);
    }

    private static CalendarDateUnit timeUnit(Path file, Variable t) throws IOException {
        String units = t.attributes().findAttValueIgnoreCase("units", null);
        if (units == null || !units.contains("since")) {
            throw new IOException(file + ": час " + t.getShortName() + " без одиниць CF «… since …»");
        }
        String calendar = t.findAttributeString("calendar", "standard").strip().toLowerCase(Locale.ROOT);
        if (!CF_STANDARD_CALENDARS.contains(calendar)) {
            throw new IOException(file + ": календар «" + calendar + "» не підтримується");
        }
        try {
            return CalendarDateUnit.of(calendar, units);
        } catch (IllegalArgumentException e) {
            throw new IOException(file + ": не вдалося розібрати одиниці часу «" + units + "»", e);
        }
    }

    private static LocalDateTime toDateTime(CalendarDateUnit unit, double value) {
        long ms = unit.makeCalendarDate(value).getMillis();
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneOffset.UTC);
    }

    /** Рівномірна координатна вісь (центри клітинок). */
    private record Axis(int n, double first, double step, boolean descending) {

        static Axis of(Path file, Variable v) throws IOException {
            double[] c = (double[]) v.read().get1DJavaArray(DataType.DOUBLE);
            if (c.length < 2) {
                throw new IOException(file + ": вісь " + v.getShortName() + " має менше двох значень");
            }
            double d = (c[c.length - 1] - c[0]) / (c.length - 1);
            double raw = Math.abs(d);
            // Для осей float32 (напр. ICE-6G_D, крок 0,2°) похибка округлення значення може перевищити
            // відносний допуск кроку: допуск не менший за FLOAT_ULP_TOLERANCE одиниць останнього розряду.
            boolean single = v.getDataType() == DataType.FLOAT;
            for (int i = 0; i < c.length; i++) {
                double tol = COORDINATE_STEP_TOLERANCE * raw;
                if (single) {
                    tol = Math.max(tol, FLOAT_ULP_TOLERANCE * Math.ulp((float) Math.abs(c[i])));
                }
                if (Math.abs(c[i] - (c[0] + i * d)) > tol) {
                    throw new IOException(file + ": вісь " + v.getShortName() + " нерівномірна біля індексу " + i);
                }
            }
            // Координати у файлах часто float32 (0,25 точно, а 0,1 — ні), тож крок і межу клітинки
            // вирівнюємо: крок — до 360°/n з цілим n (глобальні сітки ділять коло націло),
            // межу першої клітинки — до кратного кроку, якщо відхилення в межах допуску.
            double step = raw;
            double perCircle = 360.0 / raw;
            if (Math.abs(perCircle - Math.rint(perCircle)) <= COORDINATE_STEP_TOLERANCE * perCircle) {
                step = 360.0 / Math.rint(perCircle);
            }
            double sign = d < 0 ? -1.0 : 1.0;
            double edge = c[0] - sign * 0.5 * step;
            double snapped = Math.rint(edge / step) * step;
            double first = Math.abs(edge - snapped) <= COORDINATE_STEP_TOLERANCE * step
                    ? snapped + sign * 0.5 * step : c[0];
            return new Axis(c.length, first, step, d < 0);
        }

        /** Центр i-ї клітинки (з рівномірного кроку, без похибок округлення float у файлі). */
        double center(int i) {
            return descending ? first - i * step : first + i * step;
        }
    }
}
