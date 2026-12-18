package ua.geodesy.gracegw.corr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.geodesy.gracegw.corr.LoveNumbers.Frame;

/** Читання трьох форматів таблиць чисел Лява навантаження і перерахунок степеня 1 між системами відліку. */
class LoveNumbersTest {

    @TempDir
    Path dir;

    // Фрагменти справжніх файлів (перші рядки), щоб перевірити розбір кожного формату.
    private static final String HAN_WAHR = """
              l    h                 k                   l
            ************************************************
              0  -0.13273           0.                   0.
              1  -0.28796165358324  0.    1.0283235526008D-01
              2  -0.99015777857079  -0.30252982142510    2.3882296795977D-02
              3   -1.0499804506108  -0.19413374466744    6.9842389427609D-02
            """;

    private static final String WANG = """
                 n         h                l                k               nl               nk\r
                 1  -0.28566759E+00   0.10358232E+00   0.00000000E+00   0.10358232E+00   0.00000000E+00\r
                 2  -0.99079949E+00   0.23286695E-01  -0.30516104E+00   0.46573390E-01  -0.61032208E+00\r
                 3  -0.10499631E+01   0.69892136E-01  -0.19585733E+00   0.20967641E+00  -0.58757199E+00\r
            """;

    private static final String LOADDEF = """
            ------------------------------------------------------\s
            :: Load Love Numbers (Load-Deformation Coefficients)\s
            ------------------------------------------------------\s
            :: Asymptotic Love Numbers\s
            hp     |     hpp     |     nlp     |     nlpp     |     nkp     |     nkpp\s
            -6.208751859010017 6.152341551250569 1.88993805916064 -0.25281039086602725 -2.6824947170971263 8.041777290864731
            ******************   Love Numbers   ******************\s
            n   |   h   |   nl   |   nk | h_asymptotic | nl_asymptotic | nk_asymptotic\s
                  0   -0.1321753475    0.0000000000    0.0000000000             nan             nan             nan
                  1   -0.2861600452    0.1037598072    0.0000000000   -0.0564103078    1.6371276683    5.3592825738
                  2   -0.9946951791    0.0466594349   -0.6135687294   -3.1325810834    1.7635328637    1.3383939283
                  3   -1.0519843337    0.2104813664   -0.5888248083   -4.1579713419    1.8056679289   -0.0019022868
            """;

    private Path write(String name, String text) throws IOException {
        Path p = dir.resolve(name);
        Files.writeString(p, text);
        return p;
    }

    @Test
    void hanWahrColumnsHKL() throws IOException {
        LoveNumbers ln = LoveNumbers.read(LoveNumbers.Set.HAN_WAHR1995, write("love_numbers", HAN_WAHR), 3);
        assertEquals(3, ln.maxDegree());
        assertSame(Frame.CE, ln.frame());
        assertEquals(-0.30252982142510, ln.k(2), 0);
        assertEquals(-0.99015777857079, ln.h(2), 0);
        assertEquals(2.3882296795977e-02, ln.l(2), 1e-17);
        assertEquals(0.0, ln.k(0), 0);
        assertEquals(-0.13273, ln.h(0), 0);
    }

    @Test
    void wangColumnsHLKWithoutDegreeZero() throws IOException {
        LoveNumbers ln = LoveNumbers.read(LoveNumbers.Set.WANG2012, write("PREM.dat", WANG), 3);
        assertEquals(-0.30516104, ln.k(2), 0);
        assertEquals(0.23286695e-01, ln.l(2), 0);
        assertEquals(-0.10499631e+01, ln.h(3), 0);
        // Степеня 0 у файлі немає: k′0 = l′0 = 0 за означенням, h′0 невідоме.
        assertEquals(0.0, ln.k(0), 0);
        assertEquals(0.0, ln.l(0), 0);
        assertEquals(Double.NaN, ln.h(0));
    }

    @Test
    void loadDefStoresNTimesKAndL() throws IOException {
        LoveNumbers ln = LoveNumbers.read(LoveNumbers.Set.LOADDEF2019, write("lln_PREM.txt", LOADDEF), 3);
        assertEquals(-0.6135687294 / 2, ln.k(2), 1e-15);
        assertEquals(0.0466594349 / 2, ln.l(2), 1e-15);
        assertEquals(0.2104813664 / 3, ln.l(3), 1e-15);
        assertEquals(0.1037598072, ln.l(1), 0);
        assertEquals(-0.1321753475, ln.h(0), 0);
    }

    @Test
    void truncatesToRequestedDegree() throws IOException {
        LoveNumbers ln = LoveNumbers.read(LoveNumbers.Set.HAN_WAHR1995, write("love_numbers", HAN_WAHR), 2);
        assertEquals(2, ln.maxDegree());
    }

    @Test
    void requestBeyondTableIsError() throws IOException {
        Path p = write("love_numbers", HAN_WAHR);
        assertThrows(IllegalArgumentException.class, () -> LoveNumbers.read(LoveNumbers.Set.HAN_WAHR1995, p, 4));
    }

    @Test
    void missingDegreeIsError() throws IOException {
        Path p = write("love_numbers", HAN_WAHR.replace("  2  -0.99015777857079  -0.30252982142510    2.3882296795977D-02\n", ""));
        assertThrows(IllegalArgumentException.class, () -> LoveNumbers.read(LoveNumbers.Set.HAN_WAHR1995, p, 3));
    }

    @Test
    void sourceMustBeInCenterOfMassOfSolidEarth() throws IOException {
        Path p = write("love_numbers", HAN_WAHR.replace("  1  -0.28796165358324  0.  ", "  1  -0.28796165358324  0.01"));
        assertThrows(IllegalArgumentException.class, () -> LoveNumbers.read(LoveNumbers.Set.HAN_WAHR1995, p, 3));
    }

    /** Blewitt (2003): h₁, k₁, l₁ зменшуються на α; α_CM = 1, α_CF = (h₁ + 2l₁)/3. Інші степені не змінюються. */
    @Test
    void degreeOneFrameTransformation() throws IOException {
        LoveNumbers ce = LoveNumbers.read(LoveNumbers.Set.LOADDEF2019, write("lln_PREM.txt", LOADDEF), 3);
        double h1 = ce.h(1);
        double l1 = ce.l(1);
        LoveNumbers cm = ce.inFrame(Frame.CM);
        assertEquals(-1.0, cm.k(1), 0);
        assertEquals(h1 - 1, cm.h(1), 1e-15);
        assertEquals(l1 - 1, cm.l(1), 1e-15);
        LoveNumbers cf = ce.inFrame(Frame.CF);
        double alpha = (h1 + 2 * l1) / 3;
        assertEquals(-alpha, cf.k(1), 1e-15);
        // У CF вертикальне і горизонтальне зміщення степеня 1 урівноважені: h₁ + 2l₁ = 0.
        assertEquals(0.0, cf.h(1) + 2 * cf.l(1), 1e-15);
        // k₁ у CF за LoadDef — значення, вказане в TN-13 RL06.3 (Martens et al.): 0,02621347.
        assertEquals(0.02621347, cf.k(1), 1e-8);
        assertEquals(ce.k(2), cf.k(2), 0);
        // Перерахунок через проміжну систему дає те саме.
        assertEquals(cf.k(1), cm.inFrame(Frame.CF).k(1), 1e-15);
        assertEquals(ce.h(1), cf.inFrame(Frame.CE).h(1), 1e-15);
        assertSame(Frame.CF, cf.frame());
    }
}
