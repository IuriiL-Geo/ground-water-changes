package ua.geodesy.gracegw.io;

import static ua.geodesy.gracegw.io.IoConstants.TN14_END_OF_HEADER;
import static ua.geodesy.gracegw.io.IoConstants.TN14_FIELDS;
import static ua.geodesy.gracegw.io.IoConstants.TN14_SIGMA_SCALE;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Читання TN-14 ({@code TN-14_C30_C20_SLR_GSFC.txt}, Loomis et al., 2020). Формат із заголовка файлу:
 * {@code (F7.1,F10.4,E22.13,2F8.4,E22.13,2F8.4,F8.1,F10.4)} — MJD початку, рік початку, C̄20,
 * C̄20 − середнє (10⁻¹⁰), σC20 (10⁻¹⁰), C̄30, C̄30 − середнє, σC30, MJD кінця, рік кінця. Дані — після рядка
 * {@code Product:}. C̄30 до MJD 55987 — NaN.
 */
public final class Tn14Reader {

    private Tn14Reader() {
    }

    /** Записи в порядку файлу. */
    public static List<LowDegreeRecord> read(Path path) throws IOException {
        String file = path.getFileName().toString();
        List<String> lines = TextFiles.readLines(path);
        int i = 0;
        while (i < lines.size() && !lines.get(i).trim().startsWith(TN14_END_OF_HEADER)) {
            i++;
        }
        if (i == lines.size()) {
            throw new GsmFormatException(file, 0, "немає рядка «" + TN14_END_OF_HEADER + "»");
        }
        List<LowDegreeRecord> out = new ArrayList<>();
        for (i = i + 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            String[] f = line.trim().split("\\s+");
            if (f.length != TN14_FIELDS) {
                throw new GsmFormatException(file, i + 1,
                        "очікується " + TN14_FIELDS + " полів, а є " + f.length);
            }
            try {
                double mjd1 = Double.parseDouble(f[0]);
                double mjd2 = Double.parseDouble(f[8]);
                if (!(mjd2 > mjd1)) {
                    throw new GsmFormatException(file, i + 1, "MJD кінця не більший за MJD початку");
                }
                LocalDateTime start = DecimalYear.fromMjd(mjd1);
                LocalDateTime end = DecimalYear.fromMjd(mjd2);
                out.add(new LowDegreeRecord(mjd1, mjd2, start, end,
                        DecimalYear.of(DecimalYear.midpoint(start, end)),
                        TextFiles.parseNumber(f[2]), TextFiles.parseNumber(f[4]) * TN14_SIGMA_SCALE,
                        TextFiles.parseNumber(f[5]), TextFiles.parseNumber(f[7]) * TN14_SIGMA_SCALE));
            } catch (NumberFormatException e) {
                throw new GsmFormatException(file, i + 1, "неправильне число", e);
            }
        }
        return out;
    }
}
