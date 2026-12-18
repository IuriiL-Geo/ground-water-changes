package ua.geodesy.gracegw.io;

import java.util.List;
import java.util.Objects;

/**
 * Часовий ряд з однією або кількома колонками значень на спільній осі часу (десяткові роки,
 * середини інтервалів осереднення): середні по Україні й басейнах, похибки, компоненти балансу.
 *
 * @param title назва ряду
 * @param source вхідні продукти й обробка
 * @param names імена колонок значень (латиницею, без пробілів)
 * @param units одиниці колонок значень
 * @param decimalYear моменти часу, десяткові роки
 * @param data значення {@code data[колонка][момент]}; NaN — пропуск
 */
public record TimeSeries(String title, String source, List<String> names, List<String> units,
        double[] decimalYear, double[][] data) {

    public TimeSeries {
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(source, "source");
        names = List.copyOf(names);
        units = List.copyOf(units);
        Objects.requireNonNull(decimalYear, "decimalYear");
        Objects.requireNonNull(data, "data");
        if (names.size() != data.length || units.size() != data.length) {
            throw new IllegalArgumentException("Колонок значень " + data.length + ", імен " + names.size()
                    + ", одиниць " + units.size());
        }
        for (int c = 0; c < data.length; c++) {
            if (data[c].length != decimalYear.length) {
                throw new IllegalArgumentException("Колонка " + names.get(c) + ": значень " + data[c].length
                        + ", а моментів часу " + decimalYear.length);
            }
        }
        for (String s : names) {
            checkToken(s, "Імʼя колонки");
        }
        for (String s : units) {
            checkToken(s, "Одиниці");
        }
        for (String s : List.of(title, source)) {
            if (s.contains("\n") || s.contains("\r")) {
                throw new IllegalArgumentException("Назва і джерело мають бути в один рядок: " + s);
            }
        }
    }

    private static void checkToken(String s, String what) {
        if (s.isEmpty() || s.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException(what + " має бути непорожнім і без пробілів: «" + s + "»");
        }
    }

    /** Кількість моментів часу. */
    public int size() {
        return decimalYear.length;
    }

    /** Колонка значень c (без копіювання). */
    public double[] column(int c) {
        return data[c];
    }
}
