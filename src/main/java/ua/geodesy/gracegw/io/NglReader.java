package ua.geodesy.gracegw.io;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Читання продуктів Nevada Geodetic Laboratory (NGL; Blewitt et al., 2018, Eos 99, doi:10.1029/2018EO104623):
 * <ul>
 *   <li>tenv3 — щодобові координати станції (GipsyX PPP); висота = u0 (ціла частина, м) + up (м),
 *       σ висоти — стовпець sig_u; довгота у файлі може бути зсунута на −360°;</li>
 *   <li>DataHoldings.txt — перелік станцій: координати, перша й остання доба, кількість розв'язків;</li>
 *   <li>steps.txt — дати можливих стрибків: тип 1 — заміна обладнання, тип 2 — землетрус.</li>
 * </ul>
 * Формат — за описом на сторінках NGL (geodesy.unr.edu/gps_timeseries/README_tenv3.txt) [перевірити].
 */
public final class NglReader {

    /** Ряд tenv3: доби (MJD), висота і її σ, м; координати станції (довгота −180…180°). */
    public record Tenv3(String site, double[] mjd, double[] upMetres, double[] sigmaUpMetres, double latitude,
            double longitude) {
    }

    /** Станція з DataHoldings.txt. */
    public record Station(String site, double latitude, double longitude, double height, LocalDate begin,
            LocalDate end, int solutions) {
    }

    /** Тип стрибка в steps.txt. */
    public enum StepType {
        /** Тип 1: заміна антени, приймача, обтічника тощо. */
        EQUIPMENT,
        /** Тип 2: землетрус поблизу станції. */
        EARTHQUAKE
    }

    /** Стрибок: доба, тип, опис (для типу 1) або решта полів (для типу 2). */
    public record Step(LocalDate date, StepType type, String note) {
    }

    /** Перший рядок tenv3 починається так. */
    private static final String TENV3_HEADER_START = "site YYMMMDD";
    /** Перший рядок DataHoldings.txt починається так. */
    private static final String HOLDINGS_HEADER_START = "Sta";
    /** Стовпці tenv3 (від 0): MJD, u0, up, sig_u, широта, довгота. */
    private static final int COL_MJD = 3;
    private static final int COL_U0 = 11;
    private static final int COL_UP = 12;
    private static final int COL_SIG_U = 16;
    private static final int COL_LAT = 20;
    private static final int COL_LON = 21;
    private static final int TENV3_MIN_FIELDS = 22;
    /** Стовпці DataHoldings.txt: широта, довгота, висота, перша й остання доба, кількість розв'язків. */
    private static final int HOLD_MIN_FIELDS = 11;
    private static final double FULL_TURN_DEG = 360.0;
    private static final double HALF_TURN_DEG = 180.0;
    /** Дворозрядний рік у датах NGL (YYMMMDD): ≥ 80 — 19YY, інакше 20YY (спостереження GPS — з 1980-х). */
    private static final int TWO_DIGIT_YEAR_PIVOT = 80;
    private static final int CENTURY = 100;
    private static final int BASE_YEAR = 1900;

    private static final DateTimeFormatter YYMMMDD = new DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("MMMdd")
            .parseDefaulting(ChronoField.YEAR, 2000)
            .toFormatter(Locale.ROOT);

    private NglReader() {
    }

    /** Читає ряд tenv3. */
    public static Tenv3 readTenv3(Path path) throws IOException {
        List<String> lines = TextFiles.readLines(path);
        if (lines.isEmpty() || !lines.get(0).startsWith(TENV3_HEADER_START)) {
            throw new IOException(path + ": не файл tenv3 (немає заголовка «" + TENV3_HEADER_START + "»)");
        }
        int n = lines.size() - 1;
        double[] mjd = new double[n];
        double[] up = new double[n];
        double[] sig = new double[n];
        String site = null;
        double lat = Double.NaN;
        double lon = Double.NaN;
        int k = 0;
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] f = line.split("\\s+");
            if (f.length < TENV3_MIN_FIELDS) {
                throw new IOException(path + ", рядок " + (i + 1) + ": менше " + TENV3_MIN_FIELDS + " полів");
            }
            site = f[0];
            mjd[k] = Double.parseDouble(f[COL_MJD]);
            up[k] = Double.parseDouble(f[COL_U0]) + Double.parseDouble(f[COL_UP]);
            sig[k] = Double.parseDouble(f[COL_SIG_U]);
            lat = Double.parseDouble(f[COL_LAT]);
            lon = normalizeLongitude(Double.parseDouble(f[COL_LON]));
            k++;
        }
        if (k == 0) {
            throw new IOException(path + ": немає добових розв'язків");
        }
        return new Tenv3(site, java.util.Arrays.copyOf(mjd, k), java.util.Arrays.copyOf(up, k),
                java.util.Arrays.copyOf(sig, k), lat, lon);
    }

    /** Читає перелік станцій DataHoldings.txt. */
    public static List<Station> readHoldings(Path path) throws IOException {
        List<String> lines = TextFiles.readLines(path);
        if (lines.isEmpty() || !lines.get(0).startsWith(HOLDINGS_HEADER_START)) {
            throw new IOException(path + ": не перелік станцій NGL");
        }
        List<Station> out = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] f = line.split("\\s+");
            if (f.length < HOLD_MIN_FIELDS) {
                throw new IOException(path + ", рядок " + (i + 1) + ": менше " + HOLD_MIN_FIELDS + " полів");
            }
            out.add(new Station(f[0], Double.parseDouble(f[1]), normalizeLongitude(Double.parseDouble(f[2])),
                    Double.parseDouble(f[3]), LocalDate.parse(f[7]), LocalDate.parse(f[8]), Integer.parseInt(f[10])));
        }
        return out;
    }

    /** Читає steps.txt: стрибки за станціями, у порядку рядків файлу. */
    public static Map<String, List<Step>> readSteps(Path path) throws IOException {
        Map<String, List<Step>> out = new LinkedHashMap<>();
        List<String> lines = TextFiles.readLines(path);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] f = line.split("\\s+", 4);
            if (f.length < 3) {
                throw new IOException(path + ", рядок " + (i + 1) + ": менше 3 полів");
            }
            StepType type = switch (f[2]) {
                case "1" -> StepType.EQUIPMENT;
                case "2" -> StepType.EARTHQUAKE;
                default -> throw new IOException(path + ", рядок " + (i + 1) + ": невідомий тип стрибка " + f[2]);
            };
            out.computeIfAbsent(f[0], s -> new ArrayList<>())
                    .add(new Step(parseDate(f[1]), type, f.length > 3 ? f[3] : ""));
        }
        return out;
    }

    /** Дата у форматі NGL YYMMMDD, наприклад 97DEC09 → 1997-12-09. */
    static LocalDate parseDate(String s) {
        int yy = Integer.parseInt(s.substring(0, 2));
        int year = (yy >= TWO_DIGIT_YEAR_PIVOT ? BASE_YEAR : BASE_YEAR + CENTURY) + yy;
        LocalDate md = LocalDate.parse(s.substring(2), YYMMMDD);
        return LocalDate.of(year, md.getMonth(), md.getDayOfMonth());
    }

    private static double normalizeLongitude(double lon) {
        double x = lon % FULL_TURN_DEG;
        if (x > HALF_TURN_DEG) {
            x -= FULL_TURN_DEG;
        } else if (x <= -HALF_TURN_DEG) {
            x += FULL_TURN_DEG;
        }
        return x;
    }
}
