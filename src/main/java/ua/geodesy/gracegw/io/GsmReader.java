package ua.geodesy.gracegw.io;

import static ua.geodesy.gracegw.io.IoConstants.GRCOF2;
import static ua.geodesy.gracegw.io.IoConstants.GRCOF2_MIN_FIELDS;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import ua.geodesy.gracegw.sh.NormalizedLegendre;
import ua.geodesy.gracegw.sh.ShCoefficients;

/**
 * Читання файлів GSM Level-2 (RL06, RL06.3) трьох центрів, також стиснених gzip.
 *
 * <p>Формат (перевірено на файлах CSR, JPL, GFZ, GFZ ISDC, грудень 2026 р.): YAML-подібний заголовок,
 * далі рядки {@code GRCOF2 n m C S σC σS початок кінець [прапорці]}. Із заголовка беремо степінь,
 * GM ({@code earth_gravity_param → value}), a ({@code mean_equator_radius → value}), приливну систему
 * ({@code permanent_tide_flag}) і {@code unused_days}. GM і a в центрів різні (a = 6378136,46 м у GFZ),
 * тому вони обов'язкові. Інтервал осереднення — з колонок дат GRCOF2: у JPL {@code time_coverage_end}
 * має вигляд …T23:59:59, а колонки дат у CSR і JPL — 00:00 першого дня і 00:00 дня після останнього.
 *
 * <p>Перевірки: 0 ≤ m ≤ n ≤ степеня із заголовка; немає повторів; присутні всі коефіцієнти n ≥ 2;
 * однакові дати в усіх рядках; дні узгоджені з назвою (у GFZ дати можуть мати дріб доби — момент
 * першого й останнього вимірювання; середину рахуємо з цих точних моментів).
 * Відсутні C̄00, C̄10, C̄11, S̄11 (JPL їх не подає) — нулі.
 */
public final class GsmReader {

    private static final Pattern KEY_VALUE = Pattern.compile("^\\s*([A-Za-z_]+)\\s*:\\s*(.*?)\\s*$");

    private GsmReader() {
    }

    /**
     * Читає файл GSM або GAC (текст або gzip; формат рядків GRCOF2 однаковий, у GAC немає прапорця
     * приливної системи — {@link TideSystem#UNKNOWN}).
     */
    public static GsmFile read(Path path) throws IOException {
        String file = path.getFileName().toString();
        GsmFileName name;
        try {
            name = GsmFileName.parseAny(path);
        } catch (IllegalArgumentException e) {
            throw new GsmFormatException(file, 0, e.getMessage());
        }
        List<String> lines = TextFiles.readLines(path);

        Integer degree = null;
        Double gm = null;
        Double radius = null;
        String tideFlag = null;
        List<LocalDate> unused = new ArrayList<>();
        String pendingValue = null; // ключ, значення якого — у наступному рядку «value»

        int firstData = -1;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith(GRCOF2)) {
                firstData = i;
                break;
            }
            Matcher m = KEY_VALUE.matcher(line);
            if (line.startsWith("#") || !m.matches()) {
                continue;
            }
            String key = m.group(1);
            String value = m.group(2);
            try {
                switch (key) {
                    case "degree" -> degree = Integer.parseInt(value);
                    case "earth_gravity_param", "mean_equator_radius" -> pendingValue = key;
                    case "value" -> {
                        if ("earth_gravity_param".equals(pendingValue)) {
                            gm = TextFiles.parseNumber(value);
                        } else if ("mean_equator_radius".equals(pendingValue)) {
                            radius = TextFiles.parseNumber(value);
                        }
                        pendingValue = null;
                    }
                    case "permanent_tide_flag" -> tideFlag = value;
                    case "unused_days" -> unused = parseDays(value);
                    default -> {
                        // інші ключі заголовка не потрібні
                    }
                }
            } catch (NumberFormatException | DateTimeParseException e) {
                throw new GsmFormatException(file, i + 1, "неправильне значення ключа " + key + ": " + value, e);
            }
        }
        if (degree == null || degree < 2) {
            throw new GsmFormatException(file, 0, "у заголовку немає степеня (degree ≥ 2)");
        }
        if (gm == null || !(gm > 0)) {
            throw new GsmFormatException(file, 0, "у заголовку немає GM (earth_gravity_param → value)");
        }
        if (radius == null || !(radius > 0)) {
            throw new GsmFormatException(file, 0, "у заголовку немає a (mean_equator_radius → value)");
        }
        if (firstData < 0) {
            throw new GsmFormatException(file, 0, "немає рядків " + GRCOF2);
        }

        ShCoefficients coef = new ShCoefficients(degree);
        ShCoefficients sigma = new ShCoefficients(degree);
        boolean[] present = new boolean[NormalizedLegendre.size(degree)];
        LocalDateTime start = null;
        LocalDateTime end = null;
        for (int i = firstData; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            int lineNo = i + 1;
            String[] f = line.trim().split("\\s+");
            if (!GRCOF2.equals(f[0]) || f.length < GRCOF2_MIN_FIELDS) {
                throw new GsmFormatException(file, lineNo, "очікується рядок " + GRCOF2 + " з ≥ "
                        + GRCOF2_MIN_FIELDS + " полями");
            }
            try {
                int n = Integer.parseInt(f[1]);
                int m = Integer.parseInt(f[2]);
                if (m < 0 || m > n || n > degree) {
                    throw new GsmFormatException(file, lineNo,
                            "потрібно 0 ≤ m ≤ n ≤ " + degree + ", а задано n = " + n + ", m = " + m);
                }
                int k = NormalizedLegendre.index(n, m);
                if (present[k]) {
                    throw new GsmFormatException(file, lineNo, "повтор коефіцієнта n = " + n + ", m = " + m);
                }
                present[k] = true;
                coef.setC(n, m, TextFiles.parseNumber(f[3]));
                sigma.setC(n, m, TextFiles.parseNumber(f[5]));
                if (m > 0) {
                    coef.setS(n, m, TextFiles.parseNumber(f[4]));
                    sigma.setS(n, m, TextFiles.parseNumber(f[6]));
                }
                LocalDateTime s = TextFiles.parseEpoch(f[7]);
                LocalDateTime e = TextFiles.parseEpoch(f[8]);
                if (start == null) {
                    start = s;
                    end = e;
                } else if (!start.equals(s) || !end.equals(e)) {
                    throw new GsmFormatException(file, lineNo, "дати рядка відрізняються від попередніх");
                }
            } catch (NumberFormatException | DateTimeParseException e) {
                throw new GsmFormatException(file, lineNo, "неправильне число або дата", e);
            }
        }
        for (int n = 2; n <= degree; n++) {
            for (int m = 0; m <= n; m++) {
                if (!present[NormalizedLegendre.index(n, m)]) {
                    throw new GsmFormatException(file, 0, "бракує коефіцієнта n = " + n + ", m = " + m);
                }
            }
        }
        // Узгодженість із назвою на рівні діб. Зазвичай кінець — 00:00 дня після останнього (виключно),
        // але GFZ (RL06 для GRACE, окремі місяці RL06.3) записує фактичні моменти першого й останнього
        // вимірювання з дробом доби: тоді кінець припадає на останній день із назви.
        boolean startOk = start.toLocalDate().equals(name.start());
        boolean endOk = end.toLocalTime().equals(java.time.LocalTime.MIDNIGHT)
                ? end.toLocalDate().equals(name.endInclusive().plusDays(1))
                : end.toLocalDate().equals(name.endInclusive());
        if (!startOk || !endOk) {
            throw new GsmFormatException(file, 0, "дати " + start + " — " + end
                    + " не узгоджені з назвою (" + name.start() + " — " + name.endInclusive() + ")");
        }
        double mid = DecimalYear.of(DecimalYear.midpoint(start, end));
        return new GsmFile(file, name.centre(), name.mission(), name.product(), name.release(), gm, radius,
                TideSystem.fromFlag(tideFlag), degree, start, end, mid, unused, coef, sigma);
    }

    /** Розбір списку {@code [2002-04-10, 2002-04-11]} або {@code []}. */
    private static List<LocalDate> parseDays(String value) {
        String v = value.trim();
        if (v.startsWith("[")) {
            v = v.substring(1);
        }
        if (v.endsWith("]")) {
            v = v.substring(0, v.length() - 1);
        }
        List<LocalDate> out = new ArrayList<>();
        for (String s : v.split(",")) {
            if (!s.isBlank()) {
                out.add(LocalDate.parse(s.trim()));
            }
        }
        return out;
    }
}
