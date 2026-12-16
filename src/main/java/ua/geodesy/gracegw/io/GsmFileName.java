package ua.geodesy.gracegw.io;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Розібрана назва файлу GSM Level-2, наприклад {@code GSM-2_2026274-2026304_GRFO_UTCSR_BA01_0603.gz}:
 * перший і останній день (рік і номер дня, включно), місія (GRAC — GRACE, GRFO — GRACE-FO),
 * центр (UTCSR, JPLEM, GFZOP), продукт (BA01 — степінь 60, BB01 — 96), реліз (0600 — RL06, 0603 — RL06.3)
 * (GRACE-FO Level-2 Product User Handbook [розділ перевірити]).
 *
 * @param path шлях до файлу
 * @param start перший день інтервалу
 * @param endInclusive останній день інтервалу (включно)
 */
public record GsmFileName(Path path, LocalDate start, LocalDate endInclusive, String mission, String centre,
        String product, String release) {

    private static final Pattern NAME = Pattern.compile(
            "GSM-2_(\\d{4})(\\d{3})-(\\d{4})(\\d{3})_([A-Z]{4})_([A-Z]{5})_([A-Z]{2}\\d{2})_(\\d{4})(\\.gz|\\.txt)?");

    /** Чи відповідає назва шаблону GSM. */
    public static boolean matches(Path path) {
        return NAME.matcher(path.getFileName().toString()).matches();
    }

    /**
     * @throws IllegalArgumentException якщо назва не відповідає шаблону
     */
    public static GsmFileName parse(Path path) {
        Matcher m = NAME.matcher(path.getFileName().toString());
        if (!m.matches()) {
            throw new IllegalArgumentException("Назва не відповідає шаблону GSM-2_…: " + path.getFileName());
        }
        LocalDate start = LocalDate.ofYearDay(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
        LocalDate end = LocalDate.ofYearDay(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)));
        return new GsmFileName(path, start, end, m.group(5), m.group(6), m.group(7), m.group(8));
    }
}
