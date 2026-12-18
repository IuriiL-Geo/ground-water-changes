package ua.geodesy.gracegw.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.sh.ShCoefficients;

/**
 * Справжні матриці DDK і еталон репозиторію GRACE-filter ({@code data/raw/ddk}, scripts/download/ddk.sh):
 * розв'язок GFZ травня 2008 р. до і після фільтра DDK2 (файл 1d13), n ≤ 120 і n ≤ 60.
 * Запуск: {@code ./mvnw test -Dtest=DdkIT}; без даних тест пропускається.
 */
class DdkIT {

    private static final Path DIR = Path.of("data/raw/ddk");
    private static final String TEST = "tests/GSM-2_2008122-2008153_0030_EIGEN_G---_0004";

    /** Формат тестових файлів: рядок «META N …», далі «n m C S [σC σS]». */
    private static ShCoefficients readTest(Path file) throws IOException {
        List<String> lines = Files.readAllLines(file);
        int nmax = Integer.parseInt(lines.get(0).trim().split("\\s+")[1]);
        ShCoefficients x = new ShCoefficients(nmax);
        for (String line : lines.subList(1, lines.size())) {
            if (line.isBlank()) {
                continue;
            }
            String[] f = line.trim().split("\\s+");
            int n = Integer.parseInt(f[0]);
            int m = Integer.parseInt(f[1]);
            x.setC(n, m, Double.parseDouble(f[2]));
            x.setS(n, m, Double.parseDouble(f[3]));
        }
        return x;
    }

    private static double maxAbs(ShCoefficients x) {
        double max = 0;
        for (int n = 0; n <= x.maxDegree(); n++) {
            for (int m = 0; m <= n; m++) {
                max = Math.max(max, Math.max(Math.abs(x.c(n, m)), Math.abs(x.s(n, m))));
            }
        }
        return max;
    }

    /** Еталон записано з 14 значущими цифрами, тож допуск — 1e-13 від найбільшого коефіцієнта. */
    private static void assertSame(ShCoefficients ref, ShCoefficients out, int nmax) {
        double tol = 1e-13 * maxAbs(ref);
        for (int n = 0; n <= nmax; n++) {
            for (int m = 0; m <= n; m++) {
                assertEquals(ref.c(n, m), out.c(n, m), tol, "C " + n + " " + m);
                assertEquals(ref.s(n, m), out.s(n, m), tol, "S " + n + " " + m);
            }
        }
    }

    @Test
    void reproducesReferenceDdk2() throws IOException {
        assumeTrue(Files.exists(DIR.resolve(TEST + "in")), "немає " + DIR);
        DdkMatrix w = DdkFilter.load(DdkFilter.Level.DDK2, DIR);
        assertEquals(2, w.minDegree());
        assertEquals(120, w.maxDegree());
        ShCoefficients in = readTest(DIR.resolve(TEST + "in"));
        assertSame(readTest(DIR.resolve(TEST + "out")), w.apply(in), 120);

        // Експеримент 3 GRACE-filter: вхід n ≤ 60 — лівий верхній підблок.
        ShCoefficients in60 = readTest(DIR.resolve(TEST + "lmax60in"));
        assertSame(readTest(DIR.resolve(TEST + "lmax60out")), w.apply(in60), 60);

        // Експеримент 2: степені понад 120 обнуляються, решта — як в експерименті 1.
        ShCoefficients big = new ShCoefficients(125);
        for (int n = 0; n <= 125; n++) {
            for (int m = 0; m <= n; m++) {
                big.setC(n, m, n <= 120 ? in.c(n, m) : 1);
                if (m > 0) {
                    big.setS(n, m, n <= 120 ? in.s(n, m) : 1);
                }
            }
        }
        ShCoefficients out = w.apply(big);
        assertSame(readTest(DIR.resolve(TEST + "out")), out, 120);
        assertEquals(0, out.c(123, 7), 0);
    }

    @Test
    void allLevelsReadAndSmoothMoreForSmallerLevelNumber() throws IOException {
        assumeTrue(Files.exists(DIR.resolve(DdkFilter.Level.DDK1.fileName())), "немає " + DIR);
        ShCoefficients in = readTest(DIR.resolve(TEST + "in"));
        double previous = 0;
        for (DdkFilter.Level level : DdkFilter.Level.values()) {
            DdkMatrix w = DdkFilter.load(level, DIR);
            assertEquals(120, w.maxDegree());
            // Ступінь згладжування: сумарна дисперсія степенів 30…120 після фільтра зростає від DDK1 до DDK8.
            ShCoefficients out = w.apply(in);
            double power = 0;
            for (int n = 30; n <= 120; n++) {
                power += out.degreeVariance(n);
            }
            assertTrue(power > previous, level + ": " + power + " ≤ " + previous);
            previous = power;
        }
    }

    @Test
    void readmeValuesOfDdk3() throws IOException {
        assumeTrue(Files.exists(DIR.resolve(DdkFilter.Level.DDK3.fileName())), "немає " + DIR);
        // README GRACE-filter: перші п'ять елементів pack1 файлу 1d12 (блок C0, перший стовпець).
        // Блок C0 починається зі степеня 2, тож це W(n, 2) для n = 2…6; перевіряємо через одиничний вхід C̄20.
        DdkMatrix w = DdkFilter.load(DdkFilter.Level.DDK3, DIR);
        ShCoefficients unit = new ShCoefficients(120);
        unit.setC(2, 0, 1);
        ShCoefficients col = w.apply(unit);
        double[] readme = {0.999995413476564, 0.000000054102768, 0.000000668145433, -0.000000013374350,
            0.000000077291901};
        for (int i = 0; i < readme.length; i++) {
            assertEquals(readme[i], col.c(2 + i, 0), 1e-15, "n = " + (2 + i));
        }
    }
}
