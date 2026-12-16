package ua.geodesy.gracegw.io;

import static ua.geodesy.gracegw.io.IoConstants.GRCOF2;
import static ua.geodesy.gracegw.io.IoConstants.GRCOF2_MIN_FIELDS;
import static ua.geodesy.gracegw.io.IoConstants.TN13_END_OF_HEADER;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Читання TN-13 (коефіцієнти степеня 1, {@code TN-13_GEOC_<центр>_RL06.3.txt}). Формат: текстовий
 * заголовок до рядка {@code end of header ===…}, далі на кожен місяць пара рядків GRCOF2 — {@code 1 0}
 * і {@code 1 1} з однаковими датами.
 */
public final class Tn13Reader {

    private Tn13Reader() {
    }

    /** Записи в порядку файлу. */
    public static List<DegreeOneRecord> read(Path path) throws IOException {
        String file = path.getFileName().toString();
        List<String> lines = TextFiles.readLines(path);
        int i = 0;
        while (i < lines.size() && !lines.get(i).trim().toLowerCase(Locale.ROOT).startsWith(TN13_END_OF_HEADER)) {
            i++;
        }
        if (i == lines.size()) {
            throw new GsmFormatException(file, 0, "немає рядка «" + TN13_END_OF_HEADER + "»");
        }
        List<DegreeOneRecord> out = new ArrayList<>();
        Row pending = null;
        for (i = i + 1; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) {
                continue;
            }
            Row row = parse(file, i + 1, lines.get(i));
            if (row.m == 0) {
                if (pending != null) {
                    throw new GsmFormatException(file, i + 1, "рядок 1 0 без пари 1 1 перед ним");
                }
                pending = row;
            } else {
                if (pending == null || !pending.start.equals(row.start) || !pending.end.equals(row.end)) {
                    throw new GsmFormatException(file, i + 1, "рядок 1 1 без пари 1 0 з тими самими датами");
                }
                out.add(new DegreeOneRecord(row.start, row.end,
                        DecimalYear.of(DecimalYear.midpoint(row.start, row.end)),
                        pending.c, row.c, row.s, pending.sigmaC, row.sigmaC, row.sigmaS));
                pending = null;
            }
        }
        if (pending != null) {
            throw new GsmFormatException(file, 0, "останній рядок 1 0 без пари 1 1");
        }
        return out;
    }

    private record Row(int m, double c, double s, double sigmaC, double sigmaS, LocalDateTime start,
            LocalDateTime end) {
    }

    private static Row parse(String file, int lineNo, String line) throws GsmFormatException {
        String[] f = line.trim().split("\\s+");
        if (!GRCOF2.equals(f[0]) || f.length < GRCOF2_MIN_FIELDS) {
            throw new GsmFormatException(file, lineNo, "очікується рядок " + GRCOF2);
        }
        try {
            int n = Integer.parseInt(f[1]);
            int m = Integer.parseInt(f[2]);
            if (n != 1 || m < 0 || m > 1) {
                throw new GsmFormatException(file, lineNo, "очікується степінь 1, а задано n = " + n + ", m = " + m);
            }
            return new Row(m, TextFiles.parseNumber(f[3]), TextFiles.parseNumber(f[4]),
                    TextFiles.parseNumber(f[5]), TextFiles.parseNumber(f[6]),
                    TextFiles.parseEpoch(f[7]), TextFiles.parseEpoch(f[8]));
        } catch (NumberFormatException | DateTimeParseException e) {
            throw new GsmFormatException(file, lineNo, "неправильне число або дата", e);
        }
    }
}
