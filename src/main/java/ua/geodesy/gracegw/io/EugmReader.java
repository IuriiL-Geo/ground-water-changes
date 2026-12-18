package ua.geodesy.gracegw.io;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * Читач бази рівнів підземних вод EUGM (Analysis-ready European Groundwater Monitoring database;
 * Gomez et al., 2026, ESSD Discussions, essd-2026-748; Zenodo doi:10.5281/zenodo.21891416, CC BY 4.0).
 * Файли зберігає сценарій {@code scripts/download/eugm.sh}; стовпці описано в README.md набору.
 * <ul>
 *   <li>{@code EUGM_mp.csv} — метадані пунктів; координати в ETRS89 / LAEA Europe (EPSG:3035)
 *       переводяться в геодезичні ({@link Projections#etrsLaeaInverse});</li>
 *   <li>{@code EUGM_gwl.csv} (~560 МБ) — місячні рівні, м над рівнем моря; читається потоково, у пам'ять
 *       потрапляють лише вибрані пункти; береться стовпець {@code Value} (після контролю якості й вилучення
 *       викидів), місяці без нього (лише імпутація {@code Value_comp}) пропускаються;</li>
 *   <li>{@code static.csv} — статичні атрибути пунктів (літологія IHME1500 тощо), лише вибрані стовпці.</li>
 * </ul>
 * Формат — CSV за RFC 4180 (кома, лапки з подвоєнням усередині), кодування UTF-8.
 */
public final class EugmReader {

    /**
     * Пункт моніторингу: ідентифікатор, довгота і широта (градуси, ETRS89), висота поверхні, м н. р. м.,
     * глибина, м (NaN, якщо не задано), постачальник, назва горизонту, тип середовища і тип горизонту
     * (INSPIRE: unconfined, confined тощо).
     */
    public record Point(String id, double longitude, double latitude, double elevation, double depth,
                        String provider, String aquifer, String aquiferMedia, String aquiferType) {
    }

    private EugmReader() {
    }

    /** Читає метадані пунктів, ідентифікатори яких задовольняють фільтр, у порядку файлу. */
    public static List<Point> readPoints(Path file, Predicate<String> idFilter) throws IOException {
        List<Point> out = new ArrayList<>();
        try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Map<String, Integer> col = header(r, file);
            int id = column(col, IoConstants.EUGM_ID, file);
            int x = column(col, IoConstants.EUGM_X, file);
            int y = column(col, IoConstants.EUGM_Y, file);
            int elev = column(col, IoConstants.EUGM_ELEVATION, file);
            int prov = column(col, IoConstants.EUGM_PROVIDER, file);
            int depth = column(col, IoConstants.EUGM_DEPTH, file);
            int aq = column(col, IoConstants.EUGM_AQUIFER, file);
            int media = column(col, IoConstants.EUGM_AQUIFER_MEDIA, file);
            int type = column(col, IoConstants.EUGM_AQUIFER_TYPE, file);
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                List<String> f = splitCsv(line);
                if (f.size() < col.size()) {
                    throw new IOException("Замало полів у рядку «" + line + "»: " + file);
                }
                if (!idFilter.test(f.get(id))) {
                    continue;
                }
                double[] latLon = Projections.etrsLaeaInverse(number(f.get(x), file), number(f.get(y), file));
                out.add(new Point(f.get(id), Math.toDegrees(latLon[1]), Math.toDegrees(latLon[0]),
                        number(f.get(elev), file), number(f.get(depth), file), f.get(prov), f.get(aq),
                        f.get(media), f.get(type)));
            }
        }
        return List.copyOf(out);
    }

    /**
     * Читає місячні рівні (стовпець Value, м н. р. м.) вибраних пунктів.
     *
     * @return для кожного знайденого пункту — рівні за місяцями в порядку зростання
     * @throws IOException якщо немає потрібних стовпців або дата не є першим днем місяця у форматі рррр-ММ-дд
     */
    public static Map<String, SortedMap<YearMonth, Double>> readLevels(Path file, Set<String> ids) throws IOException {
        Map<String, SortedMap<YearMonth, Double>> out = new HashMap<>();
        try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Map<String, Integer> col = header(r, file);
            int id = column(col, IoConstants.EUGM_ID, file);
            int time = column(col, IoConstants.EUGM_TIME, file);
            int value = column(col, IoConstants.EUGM_VALUE, file);
            String line;
            while ((line = r.readLine()) != null) {
                // Швидкий відбір за ідентифікатором до повного розбору рядка (файл великий).
                if (line.isEmpty() || (line.charAt(0) != '"' && !ids.contains(line.substring(0, firstComma(line))))) {
                    continue;
                }
                List<String> f = splitCsv(line);
                if (!ids.contains(f.get(id))) {
                    continue;
                }
                if (f.size() <= Math.max(time, value)) {
                    throw new IOException("Замало полів у рядку «" + line + "»: " + file);
                }
                YearMonth month = month(f.get(time), file);
                String v = f.get(value);
                if (!v.isEmpty()) {
                    out.computeIfAbsent(f.get(id), k -> new TreeMap<>()).put(month, number(v, file));
                }
            }
        }
        return out;
    }

    /** Читає вибрані стовпці статичних атрибутів вибраних пунктів (значення — рядки як у файлі). */
    public static Map<String, Map<String, String>> readStatic(Path file, Set<String> ids, List<String> columns)
            throws IOException {
        Map<String, Map<String, String>> out = new HashMap<>();
        try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Map<String, Integer> col = header(r, file);
            int id = column(col, IoConstants.EUGM_ID, file);
            Map<String, Integer> wanted = new LinkedHashMap<>();
            for (String c : columns) {
                wanted.put(c, column(col, c, file));
            }
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                List<String> f = splitCsv(line);
                if (!ids.contains(f.get(id))) {
                    continue;
                }
                Map<String, String> row = new LinkedHashMap<>();
                for (Map.Entry<String, Integer> w : wanted.entrySet()) {
                    row.put(w.getKey(), w.getValue() < f.size() ? f.get(w.getValue()) : "");
                }
                out.put(f.get(id), row);
            }
        }
        return out;
    }

    /** Розбиває рядок CSV (RFC 4180, розд. 2): поля через кому, у лапках — коми й подвоєні лапки. */
    static List<String> splitCsv(String line) throws IOException {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    cur.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        if (quoted) {
            throw new IOException("Незакриті лапки в рядку CSV «" + line + "»");
        }
        out.add(cur.toString());
        return out;
    }

    private static int firstComma(String line) {
        int i = line.indexOf(',');
        return i < 0 ? line.length() : i;
    }

    private static Map<String, Integer> header(BufferedReader r, Path file) throws IOException {
        String h = r.readLine();
        if (h == null) {
            throw new IOException("Порожній файл: " + file);
        }
        if (h.startsWith("﻿")) {
            h = h.substring(1);
        }
        Map<String, Integer> col = new HashMap<>();
        List<String> names = splitCsv(h);
        for (int i = 0; i < names.size(); i++) {
            col.put(names.get(i).trim(), i);
        }
        return col;
    }

    private static int column(Map<String, Integer> col, String name, Path file) throws IOException {
        Integer i = col.get(name);
        if (i == null) {
            throw new IOException("Немає стовпця " + name + ": " + file);
        }
        return i;
    }

    private static double number(String s, Path file) throws IOException {
        if (s.isBlank()) {
            return Double.NaN;
        }
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            throw new IOException("Не число «" + s + "»: " + file, e);
        }
    }

    private static YearMonth month(String s, Path file) throws IOException {
        LocalDate d;
        try {
            d = LocalDate.parse(s.trim());
        } catch (DateTimeParseException e) {
            throw new IOException("Неправильна дата «" + s + "»: " + file, e);
        }
        if (d.getDayOfMonth() != 1) {
            throw new IOException("Очікувано перший день місяця, а не «" + s + "»: " + file);
        }
        return YearMonth.from(d);
    }
}
