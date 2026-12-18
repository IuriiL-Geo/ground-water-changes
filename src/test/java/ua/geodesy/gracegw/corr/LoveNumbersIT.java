package ua.geodesy.gracegw.corr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.LoveNumbers.Frame;

/**
 * Три таблиці чисел Лява з {@code data/raw/love} (сценарії {@code scripts/download/love_numbers.sh} і
 * {@code loaddef_lln.sh}). Запуск: {@code ./mvnw test -Dtest=LoveNumbersIT}; без даних тест пропускається.
 */
class LoveNumbersIT {

    /** Найбільший степінь продуктів BB01. */
    private static final int NMAX = 96;

    /** Велика піввісь GSM, м. */
    private static final double A = 6378136.3;

    static Path file(LoveNumbers.Set set) {
        return switch (set) {
            case WANG2012 -> Path.of("data/raw/love/gravity-toolkit/PREM-LLNs-truncated.dat");
            case HAN_WAHR1995 -> Path.of("data/raw/love/gravity-toolkit/love_numbers");
            case LOADDEF2019 -> Path.of("data/raw/love/LoadDef/lln_PREM.txt");
        };
    }

    @Test
    void threeSetsAgreeAndDegreeOneMatchesTn13() throws IOException {
        Map<LoveNumbers.Set, LoveNumbers> all = new EnumMap<>(LoveNumbers.Set.class);
        for (LoveNumbers.Set s : LoveNumbers.Set.values()) {
            assumeTrue(Files.exists(file(s)), "немає " + file(s));
            all.put(s, LoveNumbers.read(s, file(s), NMAX).inFrame(Frame.CF));
        }
        System.out.println("k′ₙ (CF) для n = 1, 2, 3, 10, 30, 60, 96:");
        for (var e : all.entrySet()) {
            LoveNumbers ln = e.getValue();
            System.out.printf(Locale.ROOT, "  %-13s %.6f %.6f %.6f %.6f %.6f %.6f %.6f%n", e.getKey(),
                    ln.k(1), ln.k(2), ln.k(3), ln.k(10), ln.k(30), ln.k(60), ln.k(96));
        }
        // k′1 (CF) за LoadDef — значення TN-13 RL06.3 (Martens et al.).
        assertEquals(0.02621347, all.get(LoveNumbers.Set.LOADDEF2019).k(1), 2e-8);
        // Відносна різниця множників EWH (1/(1+k′ₙ)) між наборами, n = 1…96.
        double[] ref = LoadFactors.ewhMillimetres(all.get(LoveNumbers.Set.LOADDEF2019), A);
        for (LoveNumbers.Set s : LoveNumbers.Set.values()) {
            double[] f = LoadFactors.ewhMillimetres(all.get(s), A);
            double max = 0;
            int at = 0;
            for (int n = 1; n <= NMAX; n++) {
                double d = Math.abs(f[n] / ref[n] - 1);
                if (d > max) {
                    max = d;
                    at = n;
                }
            }
            System.out.printf(Locale.ROOT, "  max |fₙ/fₙ(LoadDef) − 1|, %s: %.2e (n = %d)%n", s, max, at);
            // Усі три — PREM: розбіжність лише чисельна, менше 1 %.
            assertTrue(max < 0.01, s + ": " + max);
        }
    }
}
