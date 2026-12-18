package ua.geodesy.gracegw.corr;

import static ua.geodesy.gracegw.corr.CorrConstants.TN_MIN_OVERLAP_FRACTION;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Function;
import ua.geodesy.gracegw.io.DecimalYear;
import ua.geodesy.gracegw.io.DegreeOneRecord;
import ua.geodesy.gracegw.io.GsmFile;
import ua.geodesy.gracegw.io.LowDegreeRecord;
import ua.geodesy.gracegw.sh.ShCoefficients;

/**
 * Поправки низьких степенів до коефіцієнтів GSM:
 * <ul>
 *   <li>C̄20 — заміна значенням TN-14 з лазерної локації (Loomis et al., 2020) в усіх місяцях;</li>
 *   <li>C̄30 — заміна значенням TN-14 за правилом {@link C30Policy};</li>
 *   <li>C̄10, C̄11, S̄11 — додавання значень TN-13 того самого центру (Swenson et al., 2008; Sun et al., 2016).
 *       У GSM степеня 1 немає (нулі), а TN-13 подає аномалії відносно GGM05C, які «додають до GSM»
 *       (TN-13, розд. DESCRIPTION). Після віднімання середнього за опорний період відлік GGM05C зникає.</li>
 * </ul>
 * Приливна система: TN-14 подає C̄20 у zero tide; після заміни в усіх центрах C̄20 однакової системи.
 *
 * <p>Запис TN для місяця GSM — той, що найбільше перекривається з інтервалом осереднення (межі CSR і GFZ
 * відрізняються від JPL і TN на добу), і не менше ніж на {@link CorrConstants#TN_MIN_OVERLAP_FRACTION}.
 */
public final class LowDegreeReplacement {

    /**
     * Результат для одного місяця.
     *
     * @param coefficients виправлені коефіцієнти (копія)
     * @param tn14 використаний запис TN-14
     * @param tn13 використаний запис TN-13
     * @param c30Replaced чи замінено C̄30
     */
    public record Result(ShCoefficients coefficients, LowDegreeRecord tn14, DegreeOneRecord tn13,
            boolean c30Replaced) {
    }

    private final List<LowDegreeRecord> tn14;
    private final List<DegreeOneRecord> tn13;
    private final C30Policy c30Policy;

    /**
     * @param tn14 записи TN-14
     * @param tn13 записи TN-13 того центру, чиї файли GSM будуть виправлятися
     * @param c30Policy правило заміни C̄30
     */
    public LowDegreeReplacement(List<LowDegreeRecord> tn14, List<DegreeOneRecord> tn13, C30Policy c30Policy) {
        this.tn14 = List.copyOf(tn14);
        this.tn13 = List.copyOf(tn13);
        this.c30Policy = c30Policy;
    }

    /**
     * @throws MissingTechnicalNoteException якщо для місяця немає запису TN-13 або TN-14 чи потрібного C̄30
     */
    public Result apply(GsmFile f) {
        LowDegreeRecord r14 = match(f, tn14, LowDegreeRecord::start, LowDegreeRecord::end, "TN-14");
        DegreeOneRecord r13 = match(f, tn13, DegreeOneRecord::start, DegreeOneRecord::end, "TN-13");
        ShCoefficients c = f.coefficients();
        c.setC(2, 0, r14.c20());
        boolean c30 = c30Policy.replace(f.mission(), DecimalYear.midpoint(f.start(), f.end()));
        if (c30) {
            if (Double.isNaN(r14.c30())) {
                throw new MissingTechnicalNoteException(f.fileName() + ": у TN-14 немає C̄30 для інтервалу "
                        + r14.start() + " – " + r14.end());
            }
            c.setC(3, 0, r14.c30());
        }
        c.setC(1, 0, c.c(1, 0) + r13.c10());
        c.setC(1, 1, c.c(1, 1) + r13.c11());
        c.setS(1, 1, c.s(1, 1) + r13.s11());
        return new Result(c, r14, r13, c30);
    }

    /** Запис з найбільшим перекриттям інтервалу файлу. */
    private static <T> T match(GsmFile f, List<T> records, Function<T, LocalDateTime> start,
            Function<T, LocalDateTime> end, String note) {
        double length = seconds(f.start(), f.end());
        T best = null;
        double bestOverlap = 0;
        for (T r : records) {
            LocalDateTime a = max(f.start(), start.apply(r));
            LocalDateTime b = min(f.end(), end.apply(r));
            double overlap = b.isAfter(a) ? seconds(a, b) : 0;
            if (overlap > bestOverlap) {
                bestOverlap = overlap;
                best = r;
            }
        }
        if (best == null || bestOverlap < TN_MIN_OVERLAP_FRACTION * length) {
            throw new MissingTechnicalNoteException(f.fileName() + ": немає запису " + note + " для інтервалу "
                    + f.start() + " – " + f.end());
        }
        return best;
    }

    private static double seconds(LocalDateTime a, LocalDateTime b) {
        return Duration.between(a, b).toMillis() / 1000.0;
    }

    private static LocalDateTime max(LocalDateTime a, LocalDateTime b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDateTime min(LocalDateTime a, LocalDateTime b) {
        return a.isBefore(b) ? a : b;
    }
}
