package ua.geodesy.gracegw.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.filter.DestripingFilter.ShortSeries;
import ua.geodesy.gracegw.sh.ShCoefficients;

/** Декореляція смуг (Swenson &amp; Wahr, 2006) і еталон gravity-toolkit. */
class DestripingFilterTest {

    /** Читає ресурс «n m C S» (scripts/check/destripe_reference.sh). */
    private static ShCoefficients resource(String name, int nmax) throws IOException {
        ShCoefficients x = new ShCoefficients(nmax);
        try (InputStream in = DestripingFilterTest.class.getResourceAsStream("/filter/" + name)) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            for (String line : text.split("\n")) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] f = line.trim().split("\\s+");
                int n = Integer.parseInt(f[0]);
                int m = Integer.parseInt(f[1]);
                x.setC(n, m, Double.parseDouble(f[2]));
                x.setS(n, m, Double.parseDouble(f[3]));
            }
        }
        return x;
    }

    @Test
    void matchesGravityToolkit() throws IOException {
        ShCoefficients in = resource("destripe_in.txt", 60);
        ShCoefficients ref = resource("destripe_out.txt", 60);
        ShCoefficients out = DestripingFilter.swensonWahr2006().apply(in);
        // Результат — різниця близьких чисел ~1e-10, тож допуск задано відносно вхідних (1e-12 від 1e-10).
        double tol = 1e-22;
        for (int n = 0; n <= 60; n++) {
            for (int m = 0; m <= n; m++) {
                assertEquals(ref.c(n, m), out.c(n, m), tol, "C " + n + " " + m);
                assertEquals(ref.s(n, m), out.s(n, m), tol, "S " + n + " " + m);
            }
        }
    }

    @Test
    void halfWidthFollowsExponentialLaw() {
        DestripingFilter f = DestripingFilter.swensonWahr2006();
        // h(m) = max(round(15·e^(−m/10)), 2); вікно 2h+1 = 31, 13, … , 5 точок.
        assertEquals(15, f.halfWidth(0));
        assertEquals(7, f.halfWidth(7));
        assertEquals(6, f.halfWidth(10));
        assertEquals(2, f.halfWidth(20));
        assertEquals(2, f.halfWidth(60));
    }

    @Test
    void quadraticInDegreeIsRemovedAndLowOrdersKept() {
        int nmax = 60;
        ShCoefficients x = new ShCoefficients(nmax);
        for (int n = 0; n <= nmax; n++) {
            for (int m = 0; m <= n; m++) {
                // Окремі квадратичні поліноми за n для парних і непарних степенів.
                double even = 1e-10 * (1 + 0.1 * n - 0.002 * n * n);
                double odd = -2e-10 * (0.5 - 0.03 * n + 0.001 * n * n);
                x.setC(n, m, n % 2 == 0 ? even : odd);
                if (m > 0) {
                    x.setS(n, m, n % 2 == 0 ? odd : even);
                }
            }
        }
        ShCoefficients y = DestripingFilter.swensonWahr2006().apply(x);
        for (int n = 0; n <= nmax; n++) {
            for (int m = 0; m <= n; m++) {
                if (m < 5) {
                    assertEquals(x.c(n, m), y.c(n, m), 0, "m < 5 не змінюються");
                    assertEquals(x.s(n, m), y.s(n, m), 0);
                } else {
                    assertEquals(0, y.c(n, m), 1e-22, "C " + n + " " + m);
                    assertEquals(0, y.s(n, m), 1e-22, "S " + n + " " + m);
                }
            }
        }
    }

    @Test
    void shortSeriesZeroedOrKept() {
        // Для m = 58 парний ряд n = 58, 60 має 2 точки < вікна 5: ZERO — обнулити (як gravity-toolkit), KEEP — лишити.
        ShCoefficients x = new ShCoefficients(60);
        x.setC(58, 58, 1e-10);
        x.setS(60, 58, -1e-10);
        ShCoefficients zero = DestripingFilter.swensonWahr2006().apply(x);
        assertEquals(0, zero.c(58, 58), 0);
        assertEquals(0, zero.s(60, 58), 0);
        DestripingFilter keep = new DestripingFilter(15, 10, 2, 2, 5, ShortSeries.KEEP);
        ShCoefficients kept = keep.apply(x);
        assertEquals(1e-10, kept.c(58, 58), 0);
        assertEquals(-1e-10, kept.s(60, 58), 0);
    }

    @Test
    void inputIsNotModified() throws IOException {
        ShCoefficients in = resource("destripe_in.txt", 60);
        double before = in.c(30, 10);
        DestripingFilter.swensonWahr2006().apply(in);
        assertEquals(before, in.c(30, 10), 0);
    }

    @Test
    void rejectsInvalidParameters() {
        assertThrows(IllegalArgumentException.class, () -> new DestripingFilter(15, 10, 0, 2, 5, ShortSeries.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new DestripingFilter(15, 10, 1, 2, 5, ShortSeries.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new DestripingFilter(15, 0, 2, 2, 5, ShortSeries.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new DestripingFilter(15, 10, 2, -1, 5, ShortSeries.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new DestripingFilter(15, 10, 2, 2, -1, ShortSeries.ZERO));
    }
}
