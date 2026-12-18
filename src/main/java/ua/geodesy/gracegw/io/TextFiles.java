package ua.geodesy.gracegw.io;

import static ua.geodesy.gracegw.io.IoConstants.SECONDS_PER_DAY;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * Спільні засоби читання текстових файлів GRACE: gzip, числа з показником Фортрану, дати GRCOF2.
 * {@link #readLines} і {@link #parseNumber} відкриті для читачів інших пакетів (числа Лява, GIA у {@code corr}).
 */
public final class TextFiles {

    /** Перші два байти файлу gzip (RFC 1952, розд. 2.3.1). */
    private static final int GZIP_MAGIC_1 = 0x1f;
    private static final int GZIP_MAGIC_2 = 0x8b;

    private TextFiles() {
    }

    /**
     * Усі рядки файлу. Стиснення gzip визначається за сигнатурою, а не за розширенням; файл
     * розпаковується лише в пам'яті. Кодування — ISO-8859-1: файли ASCII, а будь-які сторонні байти
     * не спричинять помилки декодування.
     */
    public static List<String> readLines(Path path) throws IOException {
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(path))) {
            raw.mark(2);
            int b1 = raw.read();
            int b2 = raw.read();
            raw.reset();
            InputStream in = (b1 == GZIP_MAGIC_1 && b2 == GZIP_MAGIC_2) ? new GZIPInputStream(raw) : raw;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.ISO_8859_1))) {
                return r.lines().toList();
            }
        }
    }

    /** Число з можливим показником Фортрану (1.0D-05). */
    public static double parseNumber(String s) {
        return Double.parseDouble(s.replace('D', 'E').replace('d', 'e'));
    }

    /**
     * Дата формату GRCOF2 {@code yyyymmdd.ffff}: ціла частина — календарна дата, дробова — частка доби.
     *
     * @throws NumberFormatException або DateTimeParseException, якщо формат неправильний
     */
    static LocalDateTime parseEpoch(String s) {
        int dot = s.indexOf('.');
        String date = dot < 0 ? s : s.substring(0, dot);
        if (date.length() != 8) {
            throw new DateTimeParseException("Очікується yyyymmdd", s, 0);
        }
        LocalDate d = LocalDate.of(Integer.parseInt(date.substring(0, 4)), Integer.parseInt(date.substring(4, 6)),
                Integer.parseInt(date.substring(6, 8)));
        double frac = dot < 0 ? 0.0 : Double.parseDouble("0" + s.substring(dot));
        return d.atStartOfDay().plusNanos(Math.round(frac * SECONDS_PER_DAY * 1e9));
    }
}
