package ua.geodesy.gracegw.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.geodesy.gracegw.sh.ShCoefficients;

/** Читання двійкового формату BINV2.1 BDFULLV0 і застосування блочно-діагональної матриці DDK. */
class DdkMatrixTest {

    private static final int LMIN = 2;
    private static final int LMAX = 4;

    @TempDir
    Path dir;

    /** Рядок фіксованої довжини, доповнений пробілами. */
    private static void text(ByteBuffer b, String s, int len) {
        byte[] bytes = String.format("%-" + len + "s", s).getBytes(StandardCharsets.US_ASCII);
        b.put(bytes, 0, len);
    }

    /** Значення елемента (i, j) блоку з номером k у синтетичній матриці: діагональ 1 + k/100, поза нею (i − j)/1000. */
    private static double element(int k, int i, int j) {
        return i == j ? 1 + k / 100.0 : (i - j) / 1000.0 + k / 1e4;
    }

    /**
     * Синтетичний файл як у GRACE-filter (read_BIN.m): Lmin = 2, Lmax = 4, блоки C0, C1, S1, C2, S2, … , C4, S4.
     */
    private Path write(String type, ByteOrder order) throws IOException {
        List<int[]> blocks = new ArrayList<>(); // {порядок, розмір}
        List<String> side = new ArrayList<>();
        for (int m = 0; m <= LMAX; m++) {
            for (int trig = 0; trig < (m == 0 ? 1 : 2); trig++) {
                int lo = Math.max(LMIN, m);
                blocks.add(new int[] {m, LMAX - lo + 1});
                for (int n = lo; n <= LMAX; n++) {
                    side.add(String.format("%s %3d%3d", trig == 0 ? "TCN" : "TSN", n, m));
                }
            }
        }
        int nval = side.size();
        int pval = blocks.stream().mapToInt(x -> x[1] * x[1]).sum();
        ByteBuffer b = ByteBuffer.allocate(2 + 6 + 8 + 80 + 16 + 8 + 4 + 2 * 28 + 24 + 8 + nval * 24
                + blocks.size() * 4 + pval * 8).order(order);
        b.putShort((short) 18754);
        text(b, "NV2.1 ", 6);
        text(b, type, 8);
        text(b, "Synthetic test filter", 80);
        b.putInt(2).putInt(1).putInt(nval).putInt(0); // nints, ndbls, nval1, nval2
        b.putInt(pval).putInt(0);                     // pval1, pval2 (версія < 2.4: uint32)
        b.putInt(blocks.size());                       // nblocks
        text(b, "Lmax", 24);
        text(b, "Lmin", 24);
        b.putInt(LMAX).putInt(LMIN);
        text(b, "alpha", 24);
        b.putDouble(1e13);
        for (String s : side) {
            text(b, s, 24);
        }
        int end = 0;
        for (int[] blk : blocks) {
            end += blk[1];
            b.putInt(end);
        }
        for (int k = 0; k < blocks.size(); k++) {
            int sz = blocks.get(k)[1];
            for (int j = 0; j < sz; j++) {       // за стовпцями (column-major)
                for (int i = 0; i < sz; i++) {
                    b.putDouble(element(k, i, j));
                }
            }
        }
        Path p = dir.resolve(type.trim() + "_" + order);
        Files.write(p, b.array());
        return p;
    }

    /** Номер блоку для порядку m і тригонометричної частини (0 — cos, 1 — sin), як у filterSH.m. */
    private static int blockIndex(int m, int trig) {
        return m == 0 ? 0 : 2 * m - 1 + trig;
    }

    private static ShCoefficients input(int nmax) {
        ShCoefficients x = new ShCoefficients(nmax);
        for (int n = 0; n <= nmax; n++) {
            for (int m = 0; m <= n; m++) {
                x.setC(n, m, 1 + n + 0.1 * m);
                if (m > 0) {
                    x.setS(n, m, -2 + 0.5 * n - 0.3 * m);
                }
            }
        }
        return x;
    }

    /** Очікуваний результат для n ≤ nout = min(nmax, LMAX): блок, обрізаний до степенів ≤ nout. */
    private static double expected(ShCoefficients x, int n, int m, int trig, int nout) {
        int lo = Math.max(LMIN, m);
        if (n < lo) {
            return trig == 0 ? x.c(n, m) : x.s(n, m);
        }
        int k = blockIndex(m, trig);
        double sum = 0;
        for (int j = lo; j <= nout; j++) {
            sum += element(k, n - lo, j - lo) * (trig == 0 ? x.c(j, m) : x.s(j, m));
        }
        return sum;
    }

    @Test
    void readsHeader() throws IOException {
        DdkMatrix w = DdkMatrix.read(write("BDFULLV0", ByteOrder.LITTLE_ENDIAN));
        assertEquals(LMIN, w.minDegree());
        assertEquals(LMAX, w.maxDegree());
        assertEquals("Synthetic test filter", w.description());
    }

    @Test
    void appliesBlocksAndKeepsLowDegrees() throws IOException {
        DdkMatrix w = DdkMatrix.read(write("BDFULLV0", ByteOrder.LITTLE_ENDIAN));
        ShCoefficients x = input(LMAX);
        ShCoefficients y = w.apply(x);
        for (int n = 0; n <= LMAX; n++) {
            for (int m = 0; m <= n; m++) {
                assertEquals(expected(x, n, m, 0, LMAX), y.c(n, m), 1e-13, "C " + n + " " + m);
                if (m > 0) {
                    assertEquals(expected(x, n, m, 1, LMAX), y.s(n, m), 1e-13, "S " + n + " " + m);
                }
            }
        }
        assertEquals(x.c(1, 1), y.c(1, 1), 0);
        assertEquals(x.c(0, 0), y.c(0, 0), 0);
    }

    @Test
    void degreesAboveFilterAreZeroed() throws IOException {
        DdkMatrix w = DdkMatrix.read(write("BDFULLV0", ByteOrder.LITTLE_ENDIAN));
        ShCoefficients x = input(LMAX + 3);
        ShCoefficients y = w.apply(x);
        assertEquals(LMAX + 3, y.maxDegree());
        for (int n = LMAX + 1; n <= LMAX + 3; n++) {
            for (int m = 0; m <= n; m++) {
                assertEquals(0, y.c(n, m), 0);
                assertEquals(0, y.s(n, m), 0);
            }
        }
        assertEquals(expected(x, 3, 1, 1, LMAX), y.s(3, 1), 1e-13);
    }

    @Test
    void lowerInputDegreeUsesTopLeftSubblock() throws IOException {
        DdkMatrix w = DdkMatrix.read(write("BDFULLV0", ByteOrder.LITTLE_ENDIAN));
        ShCoefficients x = input(3);
        ShCoefficients y = w.apply(x);
        for (int n = 0; n <= 3; n++) {
            for (int m = 0; m <= n; m++) {
                assertEquals(expected(x, n, m, 0, 3), y.c(n, m), 1e-13, "C " + n + " " + m);
            }
        }
    }

    @Test
    void readsBigEndian() throws IOException {
        DdkMatrix le = DdkMatrix.read(write("BDFULLV0", ByteOrder.LITTLE_ENDIAN));
        DdkMatrix be = DdkMatrix.read(write("BDFULLV0", ByteOrder.BIG_ENDIAN));
        ShCoefficients x = input(LMAX);
        assertEquals(le.apply(x).c(4, 2), be.apply(x).c(4, 2), 0);
    }

    @Test
    void rejectsOtherMatrixTypes() throws IOException {
        Path p = write("SYMV0___", ByteOrder.LITTLE_ENDIAN);
        assertThrows(IOException.class, () -> DdkMatrix.read(p));
    }

    @Test
    void levelsMapToFiles() {
        assertEquals("Wbd_2-120.a_1d14p_4", DdkFilter.Level.DDK1.fileName());
        assertEquals("Wbd_2-120.a_1d13p_4", DdkFilter.Level.DDK2.fileName());
        assertEquals("Wbd_2-120.a_5d11p_4", DdkFilter.Level.DDK4.fileName());
        assertEquals("Wbd_2-120.a_5d9p_4", DdkFilter.Level.DDK8.fileName());
        assertEquals(1e11, DdkFilter.Level.DDK5.alpha(), 0);
    }
}
