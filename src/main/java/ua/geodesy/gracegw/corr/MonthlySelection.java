package ua.geodesy.gracegw.corr;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import ua.geodesy.gracegw.io.DecimalYear;

/**
 * Призначення місячних розв'язків календарним місяцям.
 *
 * <p>Розв'язок належить місяцю, у який потрапляє середина його інтервалу осереднення. Через вимкнення
 * акселерометрів і керування живленням GRACE окремі розв'язки зсунуті на півмісяця, і два розв'язки
 * можуть отримати той самий місяць, тоді як сусідній лишається порожнім. Такий конфлікт розв'язується
 * так само, як у таблиці «GRACE months» JPL (https://grace.jpl.nasa.gov/data/grace-months/) і в gravity-toolkit
 * ({@code time.adjust_months}): пізніший розв'язок переходить у наступний місяць, якщо той порожній, інакше
 * раніший — у попередній, якщо порожній той. На даних 18.12.2026 це листопад 2011 р. (CSR, GFZ), грудень 2011 р.
 * (JPL) і травень 2015 р. (усі центри). Якщо обидва сусіди зайняті, діє {@link OverlapPolicy}.
 * Перекриття кількох діб на межах сусідніх місяців (більшість із 53, знайдених {@code GsmCatalog.overlaps})
 * конфліктом не є.
 */
public final class MonthlySelection {

    /** Що робити, коли кілька розв'язків лишилися в одному місяці. */
    public enum OverlapPolicy {
        /** Залишити розв'язок із найбільшою частиною інтервалу в цьому місяці; за рівності — довший. */
        LARGEST_OVERLAP,
        /** Залишити всі; коефіцієнти осереднює той, хто будує ряд. */
        AVERAGE
    }

    /**
     * Місяць ряду.
     *
     * @param month календарний місяць
     * @param solutions розв'язки цього місяця (один, або кілька за {@link OverlapPolicy#AVERAGE})
     * @param note опис перенесення чи відкидання; порожній, якщо конфлікту не було
     */
    public record Month<T>(YearMonth month, List<T> solutions, String note) {
        public Month {
            solutions = List.copyOf(solutions);
        }
    }

    private MonthlySelection() {
    }

    /**
     * @param items розв'язки одного центру і продукту
     * @param start початок інтервалу
     * @param end кінець інтервалу (виключно)
     * @param name назва для журналу
     */
    public static <T> List<Month<T>> assign(List<T> items, Function<T, LocalDateTime> start,
            Function<T, LocalDateTime> end, Function<T, String> name, OverlapPolicy policy) {
        Function<T, LocalDateTime> mid = x -> DecimalYear.midpoint(start.apply(x), end.apply(x));
        TreeMap<YearMonth, List<T>> byMonth = new TreeMap<>();
        for (T x : items) {
            byMonth.computeIfAbsent(YearMonth.from(mid.apply(x)), k -> new ArrayList<>()).add(x);
        }
        Map<YearMonth, String> notes = new TreeMap<>();
        // Перенесення в порожній сусідній місяць; перелік конфліктів фіксуємо до змін.
        List<YearMonth> conflicts = byMonth.entrySet().stream().filter(e -> e.getValue().size() == 2)
                .map(Map.Entry::getKey).toList();
        for (YearMonth m : conflicts) {
            List<T> two = byMonth.get(m);
            two.sort(Comparator.comparing(mid));
            YearMonth next = m.plusMonths(1);
            YearMonth prev = m.minusMonths(1);
            if (!byMonth.containsKey(next)) {
                T moved = two.remove(1);
                byMonth.put(next, new ArrayList<>(List.of(moved)));
                notes.put(next, name.apply(moved) + ": середина в " + m + ", перенесено в порожній " + next);
            } else if (!byMonth.containsKey(prev)) {
                T moved = two.remove(0);
                byMonth.put(prev, new ArrayList<>(List.of(moved)));
                notes.put(prev, name.apply(moved) + ": середина в " + m + ", перенесено в порожній " + prev);
            }
        }
        List<Month<T>> out = new ArrayList<>();
        for (var e : byMonth.entrySet()) {
            YearMonth m = e.getKey();
            List<T> sols = e.getValue();
            String note = notes.getOrDefault(m, "");
            if (sols.size() > 1 && policy == OverlapPolicy.LARGEST_OVERLAP) {
                Comparator<T> byOverlap = Comparator.comparingDouble((T x) -> inMonth(x, m, start, end))
                        .thenComparingDouble(x -> seconds(start.apply(x), end.apply(x)));
                T keep = sols.stream().max(byOverlap).orElseThrow();
                List<String> dropped = sols.stream().filter(x -> x != keep).map(name).toList();
                note = "у " + m + " кілька розв'язків; залишено " + name.apply(keep) + ", відкинуто " + dropped;
                sols = List.of(keep);
            } else if (sols.size() > 1) {
                note = "у " + m + " осереднено " + sols.stream().map(name).toList();
            }
            out.add(new Month<>(m, sols, note));
        }
        return out;
    }

    /** Частина інтервалу розв'язку, що припадає на місяць, с. */
    private static <T> double inMonth(T x, YearMonth m, Function<T, LocalDateTime> start,
            Function<T, LocalDateTime> end) {
        LocalDateTime a = m.atDay(1).atStartOfDay();
        LocalDateTime b = m.plusMonths(1).atDay(1).atStartOfDay();
        LocalDateTime s = start.apply(x).isAfter(a) ? start.apply(x) : a;
        LocalDateTime e = end.apply(x).isBefore(b) ? end.apply(x) : b;
        return e.isAfter(s) ? seconds(s, e) : 0;
    }

    private static double seconds(LocalDateTime a, LocalDateTime b) {
        return Duration.between(a, b).toMillis() / 1000.0;
    }
}
