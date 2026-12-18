package ua.geodesy.gracegw.hydro;

import static java.time.temporal.ChronoUnit.MONTHS;
import static ua.geodesy.gracegw.hydro.HydroConstants.KM2_M_TO_KM3;
import static ua.geodesy.gracegw.hydro.HydroConstants.MONTHS_PER_YEAR;
import static ua.geodesy.gracegw.hydro.HydroConstants.SWS_MAX_GAP_MONTHS;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import ua.geodesy.gracegw.io.DahitiReader.Level;

/**
 * Місячний ряд зміни об'єму водосховища ΔV (км³) з рівнів альтиметрії DAHITI.
 *
 * <p>Площ, гіпсометрії і рядів об'єму DAHITI для водосховищ України не надає, тому
 * ΔV = A·(h − h₀)·10⁻³ (A — площа дзеркала за НПР, км²; h — місячний середній рівень, м). Наближення
 * сталої площі занижує ΔV при пониженні рівня і завищує при підвищенні; для робочих коливань
 * рівня водосховищ каскаду (до 1–2 м) похибка становить кілька відсотків.
 *
 * <p>Опорний рівень h₀ — середнє 12 середніх рівнів за календарними місяцями років до
 * {@code climatologyEnd}. Тому середнє кліматології за рік дорівнює нулю, а пропуски не зміщують h₀.
 * Місяці без вимірів заповнюються так:
 * <ul>
 *   <li>пропуск до {@link HydroConstants#SWS_MAX_GAP_MONTHS} місяців між вимірами — лінійна інтерполяція;</li>
 *   <li>довші пропуски і місяці поза рядом — середній сезонний хід (кліматологія) тих самих років.</li>
 * </ul>
 *
 * <p>Спорожнення (знищення греблі): виміри після дати події не використовуються, бо альтиметрія
 * бачить уже русло, а не водосховище. Від дня події об'єм дорівнює залишковому:
 * ΔV = V_зал − [V_НПР + A·(h₀ − h_НПР)·10⁻³]. У місяці події значення зважується за кількістю днів
 * до і після.
 */
public final class ReservoirStorage {

    /** Походження місячного значення. */
    public enum Flag {
        /** Середнє вимірів місяця. */
        OBSERVED,
        /** Лінійна інтерполяція короткого пропуску. */
        INTERPOLATED,
        /** Середній сезонний хід. */
        CLIMATOLOGY,
        /** Після спорожнення (знищення греблі), повністю або частково в місяці події. */
        DRAINED
    }

    /** Ряд ΔV (км³) на заданих місяцях і походження кожного значення. */
    public record Series(List<YearMonth> months, double[] volume, Flag[] flags) {
    }

    /**
     * Спорожнення водосховища.
     *
     * @param date            день події; від нього об'єм — залишковий
     * @param volumeAtNplKm3  повний об'єм за НПР, км³
     * @param nplHeight       НПР у системі висот DAHITI, м
     * @param residualKm3     залишковий об'єм після спорожнення, км³
     */
    public record Drainage(LocalDate date, double volumeAtNplKm3, double nplHeight, double residualKm3) {
    }

    private ReservoirStorage() {
    }

    /** Місячні середні рівні; виміри від дня {@code before} (якщо задано) відкидаються. */
    static NavigableMap<YearMonth, Double> monthlyLevels(List<Level> levels, LocalDate before) {
        TreeMap<YearMonth, double[]> acc = new TreeMap<>();
        for (Level l : levels) {
            if (before != null && !l.time().toLocalDate().isBefore(before)) {
                continue;
            }
            double[] a = acc.computeIfAbsent(YearMonth.from(l.time()), k -> new double[2]);
            a[0] += l.height();
            a[1]++;
        }
        TreeMap<YearMonth, Double> out = new TreeMap<>();
        acc.forEach((m, a) -> out.put(m, a[0] / a[1]));
        return out;
    }

    /**
     * Будує ряд ΔV на заданих місяцях.
     *
     * @param levels         виміри рівня (м)
     * @param areaKm2        площа дзеркала за НПР, км²
     * @param months         місяці результату
     * @param climatologyEnd перший місяць, що не входить у кліматологію й опорний рівень
     * @param drainage       спорожнення або {@code null}
     * @throws IllegalArgumentException якщо до {@code climatologyEnd} немає жодного виміру
     */
    public static Series build(List<Level> levels, double areaKm2, List<YearMonth> months,
            YearMonth climatologyEnd, Drainage drainage) {
        NavigableMap<YearMonth, Double> h = monthlyLevels(levels, drainage == null ? null : drainage.date());
        double[] clim = climatology(h.headMap(climatologyEnd, false));
        double ref = 0;
        for (double c : clim) {
            ref += c / MONTHS_PER_YEAR;
        }
        double[] volume = new double[months.size()];
        Flag[] flags = new Flag[months.size()];
        for (int k = 0; k < months.size(); k++) {
            YearMonth m = months.get(k);
            double level;
            Double obs = h.get(m);
            Map.Entry<YearMonth, Double> lo = h.lowerEntry(m);
            Map.Entry<YearMonth, Double> hi = h.higherEntry(m);
            if (obs != null) {
                level = obs;
                flags[k] = Flag.OBSERVED;
            } else if (lo != null && hi != null && lo.getKey().until(hi.getKey(), MONTHS) <= SWS_MAX_GAP_MONTHS + 1) {
                double span = lo.getKey().until(hi.getKey(), MONTHS);
                double w = lo.getKey().until(m, MONTHS) / span;
                level = lo.getValue() + w * (hi.getValue() - lo.getValue());
                flags[k] = Flag.INTERPOLATED;
            } else {
                level = clim[m.getMonthValue() - 1];
                flags[k] = Flag.CLIMATOLOGY;
            }
            volume[k] = areaKm2 * (level - ref) * KM2_M_TO_KM3;
            if (drainage != null) {
                YearMonth event = YearMonth.from(drainage.date());
                if (!m.isBefore(event)) {
                    double drained = drainage.residualKm3()
                            - (drainage.volumeAtNplKm3() + areaKm2 * (ref - drainage.nplHeight()) * KM2_M_TO_KM3);
                    // Частка місяця до події: дні 1 … (день події − 1).
                    double before = m.equals(event)
                            ? (drainage.date().getDayOfMonth() - 1) / (double) event.lengthOfMonth() : 0.0;
                    volume[k] = before * volume[k] + (1 - before) * drained;
                    flags[k] = Flag.DRAINED;
                }
            }
        }
        return new Series(List.copyOf(months), volume, flags);
    }

    /**
     * Середні рівні за календарними місяцями; відсутні календарні місяці — лінійна інтерполяція між
     * найближчими наявними (по колу року).
     */
    private static double[] climatology(Map<YearMonth, Double> h) {
        double[] sum = new double[MONTHS_PER_YEAR];
        int[] n = new int[MONTHS_PER_YEAR];
        h.forEach((m, v) -> {
            sum[m.getMonthValue() - 1] += v;
            n[m.getMonthValue() - 1]++;
        });
        double[] c = new double[MONTHS_PER_YEAR];
        boolean any = false;
        for (int i = 0; i < MONTHS_PER_YEAR; i++) {
            c[i] = n[i] > 0 ? sum[i] / n[i] : Double.NaN;
            any |= n[i] > 0;
        }
        if (!any) {
            throw new IllegalArgumentException("Немає вимірів рівня до межі кліматології");
        }
        double[] out = c.clone();
        for (int i = 0; i < MONTHS_PER_YEAR; i++) {
            if (!Double.isNaN(c[i])) {
                continue;
            }
            int back = 1;
            while (Double.isNaN(c[Math.floorMod(i - back, MONTHS_PER_YEAR)])) {
                back++;
            }
            int fwd = 1;
            while (Double.isNaN(c[(i + fwd) % MONTHS_PER_YEAR])) {
                fwd++;
            }
            double a = c[Math.floorMod(i - back, MONTHS_PER_YEAR)];
            double b = c[(i + fwd) % MONTHS_PER_YEAR];
            out[i] = a + (b - a) * back / (back + fwd);
        }
        return out;
    }
}
