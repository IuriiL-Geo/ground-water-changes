package ua.geodesy.gracegw.io;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Розібрана назва файлу Level-2, наприклад {@code GSM-2_2026274-2026304_GRFO_UTCSR_BA01_0603.gz}:
 * тип продукту (GSM — гравітаційне поле, GAC — неприпливні атмосфера й океан AOD1B), перший і останній
 * день (рік і номер дня, включно), місія (GRAC — GRACE, GRFO — GRACE-FO), центр (UTCSR, JPLEM, GFZOP),
 * продукт (BA01 — степінь 60, BB01 — 96, BC01 — 180 для GAC), реліз (0600 — RL06, 0603 — RL06.3)
 * (GRACE-FO Level-2 Product User Handbook [розділ перевірити]).
 *
 * @param path шлях до файлу
 * @param start перший день інтервалу
 * @param endInclusive останній день інтервалу (включно)
 * @param kind тип продукту
 */
public record GsmFileName(Path path, LocalDate start, LocalDate endInclusive, String mission, String centre,
        String product, String release, Kind kind) {

    /** Тип продукту Level-2 (префікс назви файлу). */
    public enum Kind {
        /** Місячне гравітаційне поле. */
        GSM,
        /** Місячні середні AOD1B: неприпливні атмосфера й океан. */
        GAC
    }

    private static final Pattern NAME = Pattern.compile(
            "(GSM|GAC)-2_(\\d{4})(\\d{3})-(\\d{4})(\\d{3})_([A-Z]{4})_([A-Z]{5})_([A-Z]{2}\\d{2})_(\\d{4})(\\.gz|\\.txt)?");

    /** Чи відповідає назва шаблону GSM. */
    public static boolean matches(Path path) {
        return matches(path, Kind.GSM);
    }

    /** Чи відповідає назва шаблону продукту {@code kind}. */
    public static boolean matches(Path path, Kind kind) {
        Matcher m = NAME.matcher(path.getFileName().toString());
        return m.matches() && kind.name().equals(m.group(1));
    }

    /**
     * Розбір назви файлу GSM.
     *
     * @throws IllegalArgumentException якщо назва не відповідає шаблону GSM
     */
    public static GsmFileName parse(Path path) {
        return parse(path, Kind.GSM);
    }

    /**
     * Розбір назви файлу продукту {@code kind}.
     *
     * @throws IllegalArgumentException якщо назва не відповідає шаблону цього продукту
     */
    public static GsmFileName parse(Path path, Kind kind) {
        GsmFileName n = parseAny(path);
        if (n.kind() != kind) {
            throw new IllegalArgumentException("Назва не відповідає шаблону " + kind + "-2_…: " + path.getFileName());
        }
        return n;
    }

    /**
     * Розбір назви файлу будь-якого з продуктів {@link Kind}.
     *
     * @throws IllegalArgumentException якщо назва не відповідає шаблону
     */
    public static GsmFileName parseAny(Path path) {
        Matcher m = NAME.matcher(path.getFileName().toString());
        if (!m.matches()) {
            throw new IllegalArgumentException("Назва не відповідає шаблону GSM-2_… або GAC-2_…: " + path.getFileName());
        }
        LocalDate start = LocalDate.ofYearDay(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
        LocalDate end = LocalDate.ofYearDay(Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)));
        return new GsmFileName(path, start, end, m.group(6), m.group(7), m.group(8), m.group(9),
                Kind.valueOf(m.group(1)));
    }
}
