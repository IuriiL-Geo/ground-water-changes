package ua.geodesy.gracegw.io;

import static ua.geodesy.gracegw.io.IoConstants.TS_DECIMAL_YEAR_FORMAT;
import static ua.geodesy.gracegw.io.IoConstants.TS_VALUE_FORMAT;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Текстовий формат часових рядів для GMT ({@code gmt plot}) і для подальшої статистики.
 *
 * <pre>
 * # title: Середня TWSA по Україні
 * # source: CSR RL06.3, фільтр Гауса 300 км
 * # columns: decimal_year twsa sigma
 * # units: year mm mm
 * 2004.042350 12.346 1.200
 * 2004.123288 NaN 1.300
 * </pre>
 *
 * Кодування UTF-8; рядки з {@code #} — коментарі (GMT їх пропускає). Числа завжди з крапкою
 * ({@link Locale#ROOT}), пропуск — {@code NaN}. Десятковий рік — 6 знаків (≈ 32 с), значення — 3 знаки.
 */
public final class TimeSeriesText {

    private static final String TITLE = "title";
    private static final String SOURCE = "source";
    private static final String COLUMNS = "columns";
    private static final String UNITS = "units";
    private static final String TIME_NAME = "decimal_year";
    private static final String TIME_UNITS = "year";
    private static final String COMMENT = "#";
    private static final String KEY_SEPARATOR = ":";

    private TimeSeriesText() {
    }

    /** Записує ряд (наявний файл перезаписується; не в {@code data/raw}). */
    public static void write(Path path, TimeSeries s) throws IOException {
        Path p = OutputPaths.prepare(path);
        try (BufferedWriter w = Files.newBufferedWriter(p, StandardCharsets.UTF_8)) {
            w.write(header(TITLE, s.title()));
            w.write(header(SOURCE, s.source()));
            w.write(header(COLUMNS, TIME_NAME + " " + String.join(" ", s.names())));
            w.write(header(UNITS, TIME_UNITS + " " + String.join(" ", s.units())));
            for (int k = 0; k < s.size(); k++) {
                StringBuilder line = new StringBuilder(format(TS_DECIMAL_YEAR_FORMAT, s.decimalYear()[k]));
                for (int c = 0; c < s.data().length; c++) {
                    line.append(' ').append(format(TS_VALUE_FORMAT, s.data()[c][k]));
                }
                w.write(line.append('\n').toString());
            }
        }
    }

    private static String header(String key, String value) {
        return COMMENT + " " + key + KEY_SEPARATOR + " " + value + "\n";
    }

    private static String format(String fmt, double v) {
        return Double.isNaN(v) ? "NaN" : String.format(Locale.ROOT, fmt, v);
    }

    /**
     * Читає ряд, записаний {@link #write}. Інші коментарі й порожні рядки пропускаються; роздільник
     * колонок — будь-які пробільні символи.
     *
     * @throws IOException якщо немає рядка {@code # columns:} або кількість полів у рядку інша
     */
    public static TimeSeries read(Path path) throws IOException {
        String title = "";
        String source = "";
        List<String> columns = null;
        List<String> units = null;
        List<double[]> rows = new ArrayList<>();
        int lineNo = 0;
        for (String raw : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            lineNo++;
            String line = raw.strip();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith(COMMENT)) {
                String body = line.substring(COMMENT.length()).strip();
                int colon = body.indexOf(KEY_SEPARATOR);
                if (colon < 0) {
                    continue;
                }
                String key = body.substring(0, colon).strip();
                String value = body.substring(colon + 1).strip();
                switch (key) {
                    case TITLE -> title = value;
                    case SOURCE -> source = value;
                    case COLUMNS -> columns = Arrays.asList(value.split("\\s+"));
                    case UNITS -> units = Arrays.asList(value.split("\\s+"));
                    default -> { }
                }
                continue;
            }
            if (columns == null) {
                throw new IOException(path + ":" + lineNo + ": дані перед рядком «# columns:»");
            }
            String[] f = line.split("\\s+");
            if (f.length != columns.size()) {
                throw new IOException(path + ":" + lineNo + ": полів " + f.length + ", а колонок " + columns.size());
            }
            double[] row = new double[f.length];
            try {
                for (int c = 0; c < f.length; c++) {
                    row[c] = Double.parseDouble(f[c]);
                }
            } catch (NumberFormatException e) {
                throw new IOException(path + ":" + lineNo + ": не число: " + line, e);
            }
            rows.add(row);
        }
        if (columns == null || columns.size() < 2) {
            throw new IOException(path + ": немає рядка «# columns:» з часом і хоча б однією колонкою");
        }
        if (units == null || units.size() != columns.size()) {
            throw new IOException(path + ": рядок «# units:» відсутній або не відповідає колонкам");
        }
        int n = rows.size();
        int nc = columns.size() - 1;
        double[] t = new double[n];
        double[][] data = new double[nc][n];
        for (int k = 0; k < n; k++) {
            t[k] = rows.get(k)[0];
            for (int c = 0; c < nc; c++) {
                data[c][k] = rows.get(k)[c + 1];
            }
        }
        return new TimeSeries(title, source, columns.subList(1, columns.size()), units.subList(1, units.size()),
                t, data);
    }
}
