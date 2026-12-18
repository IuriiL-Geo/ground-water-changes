package ua.geodesy.gracegw.io;

import static ua.geodesy.gracegw.io.IoConstants.CF_CONVENTIONS;
import static ua.geodesy.gracegw.io.IoConstants.GMT_PIXEL_REGISTRATION;
import static ua.geodesy.gracegw.io.IoConstants.NC_TIME_EPOCH;
import static ua.geodesy.gracegw.io.IoConstants.NC_TIME_UNITS;
import static ua.geodesy.gracegw.io.IoConstants.SECONDS_PER_DAY;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ucar.ma2.Array;
import ucar.ma2.DataType;
import ucar.ma2.InvalidRangeException;
import ucar.nc2.Attribute;
import ucar.nc2.Variable;
import ucar.nc2.write.NetcdfFileFormat;
import ucar.nc2.write.NetcdfFormatWriter;

/**
 * Запис {@link GridSeries} у netCDF-3 (64-bit offset) за конвенціями CF і COARDS — формат, який GMT
 * читає напряму ({@code gmt grdimage файл.nc}, для ряду — {@code файл.nc?ewh[k]}).
 *
 * <p>Статичне поле (тренд, амплітуда, окремий місяць) записується двовимірним, і GMT читає його без
 * імені змінної: {@code gmt grdimage файл.nc}. У файлі ряду GMT без імені взяв би {@code time_bounds},
 * тому там імʼя обовʼязкове: {@code файл.nc?ewh[k]} (перевірено {@code scripts/check/netcdf_gmt.sh}).
 *
 * <p>Структура файлу:
 * <ul>
 *   <li>виміри {@code lat}, {@code lon}; для ряду — ще {@code time} і {@code nv} = 2;</li>
 *   <li>{@code lat}, {@code lon} (double, центри клітинок) з {@code actual_range} = межі клітинок:
 *       за ним GMT визначає реєстрацію за клітинками; додатково глобальний {@code node_offset = 1};</li>
 *   <li>значення — float32 з {@code _FillValue = NaN} (точності float, ~7 значущих цифр, для мм EWH
 *       з запасом);</li>
 *   <li>{@code time} — середина інтервалу в добах від 2002-01-01, {@code time_bounds} (якщо межі
 *       відомі) і {@code decimal_year} — десятковий рік середини інтервалу.</li>
 * </ul>
 */
public final class NetcdfGridWriter {

    private NetcdfGridWriter() {
    }

    /**
     * Записує поле або ряд полів.
     *
     * @param path файл призначення (не в {@code data/raw}); наявний файл перезаписується
     * @param title глобальний атрибут {@code title}
     * @param source глобальний атрибут {@code source}: вхідні продукти й обробка
     */
    public static void write(Path path, GridSeries s, String title, String source) throws IOException {
        Path p = OutputPaths.prepare(path);
        GeographicGrid g = s.grid();
        int nlat = g.nlat();
        int nlon = g.nlon();

        NetcdfFormatWriter.Builder b = NetcdfFormatWriter.createNewNetcdf3(p.toString())
                .setFormat(NetcdfFileFormat.NETCDF3_64BIT_OFFSET);
        b.addAttribute(new Attribute("Conventions", CF_CONVENTIONS));
        b.addAttribute(new Attribute("title", title));
        b.addAttribute(new Attribute("source", source));
        b.addAttribute(new Attribute("history", LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS)
                .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) + "Z: " + NetcdfGridWriter.class.getName()));
        b.addAttribute(new Attribute("node_offset", GMT_PIXEL_REGISTRATION));

        b.addDimension("lat", nlat);
        b.addDimension("lon", nlon);
        b.addVariable("lat", DataType.DOUBLE, "lat")
                .addAttribute(new Attribute("units", "degrees_north"))
                .addAttribute(new Attribute("standard_name", "latitude"))
                .addAttribute(new Attribute("long_name", "latitude"))
                .addAttribute(range(g.latSouthBound(0), g.latNorthBound(nlat - 1)));
        b.addVariable("lon", DataType.DOUBLE, "lon")
                .addAttribute(new Attribute("units", "degrees_east"))
                .addAttribute(new Attribute("standard_name", "longitude"))
                .addAttribute(new Attribute("long_name", "longitude"))
                .addAttribute(range(g.lonWestBound(0), g.lonEastBound(nlon - 1)));

        // Змінну значень оголошуємо першою після координат (зручно для програм, що беруть першу
        // змінну даних). GMT 6.5 без імені бере першу змінну рівно з двома вимірами — у ряді це
        // time_bounds, тому для рядів імʼя в GMT вказують завжди: файл.nc?ewh[k].
        if (s.hasTime()) {
            b.addDimension("time", s.size());
            if (s.hasBounds()) {
                b.addDimension("nv", 2);
            }
        }
        b.addVariable(s.name(), DataType.FLOAT, s.hasTime() ? "time lat lon" : "lat lon")
                .addAttribute(new Attribute("units", s.units()))
                .addAttribute(new Attribute("long_name", s.longName()))
                .addAttribute(new Attribute("_FillValue", Float.NaN));
        if (s.hasTime()) {
            Variable.Builder<?> time = b.addVariable("time", DataType.DOUBLE, "time")
                    .addAttribute(new Attribute("units", NC_TIME_UNITS))
                    .addAttribute(new Attribute("standard_name", "time"))
                    .addAttribute(new Attribute("long_name", "середина інтервалу осереднення"))
                    .addAttribute(new Attribute("calendar", "standard"));
            if (s.hasBounds()) {
                time.addAttribute(new Attribute("bounds", "time_bounds"));
                b.addVariable("time_bounds", DataType.DOUBLE, "time nv")
                        .addAttribute(new Attribute("units", NC_TIME_UNITS));
            }
            b.addVariable("decimal_year", DataType.DOUBLE, "time")
                    .addAttribute(new Attribute("units", "year"))
                    .addAttribute(new Attribute("long_name", "десятковий рік середини інтервалу"));
        }

        try (NetcdfFormatWriter w = b.build()) {
            w.write("lat", Array.makeFromJavaArray(g.latitudes()));
            w.write("lon", Array.makeFromJavaArray(g.longitudes()));
            if (s.hasTime()) {
                int n = s.size();
                double[] t = new double[n];
                double[] dy = new double[n];
                for (int k = 0; k < n; k++) {
                    t[k] = days(s.time()[k]);
                    dy[k] = s.decimalYear(k);
                }
                w.write("time", Array.makeFromJavaArray(t));
                w.write("decimal_year", Array.makeFromJavaArray(dy));
                if (s.hasBounds()) {
                    double[][] tb = new double[n][2];
                    for (int k = 0; k < n; k++) {
                        tb[k][0] = days(s.start()[k]);
                        tb[k][1] = days(s.end()[k]);
                    }
                    w.write("time_bounds", Array.makeFromJavaArray(tb));
                }
            }
            float[][][] v = new float[s.size()][nlat][nlon];
            for (int k = 0; k < s.size(); k++) {
                for (int i = 0; i < nlat; i++) {
                    for (int j = 0; j < nlon; j++) {
                        v[k][i][j] = (float) s.values()[k][i][j];
                    }
                }
            }
            Array a = Array.makeFromJavaArray(s.hasTime() ? v : v[0]);
            w.write(s.name(), a);
        } catch (InvalidRangeException e) {
            throw new IllegalStateException("Внутрішня помилка розмірів масивів netCDF", e);
        }
    }

    private static Attribute range(double lo, double hi) {
        return new Attribute("actual_range", Array.makeFromJavaArray(new double[] {lo, hi}));
    }

    /** Доби від {@link IoConstants#NC_TIME_EPOCH}. */
    static double days(LocalDateTime t) {
        Duration d = Duration.between(NC_TIME_EPOCH, t);
        return (d.getSeconds() + d.getNano() * 1e-9) / SECONDS_PER_DAY;
    }
}
