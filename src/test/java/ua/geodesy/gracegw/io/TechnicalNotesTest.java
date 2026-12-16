package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Тести читання TN-13 (степінь 1) і TN-14 (C̄20, C̄30) на уривках справжніх файлів. */
class TechnicalNotesTest {

    private static final String TN13 = "TN-13_GEOC_CSR_RL06.3_sample.txt";
    private static final String TN14 = "TN-14_C30_C20_SLR_GSFC_sample.txt";

    @TempDir
    Path tmp;

    @Test
    void readsTn13() throws IOException {
        List<DegreeOneRecord> r = Tn13Reader.read(GsmReaderTest.resource(TN13));
        assertEquals(4, r.size());
        DegreeOneRecord first = r.get(0);
        assertEquals(LocalDateTime.of(2002, 4, 5, 0, 0), first.start());
        assertEquals(LocalDateTime.of(2002, 5, 1, 0, 0), first.end());
        assertEquals(2002.0 + 107.0 / 365.0, first.midYear(), 1e-12);
        assertEquals(5.120437146e-10, first.c10());
        assertEquals(2.897447347e-10, first.c11());
        assertEquals(-6.826708442e-11, first.s11());
        assertEquals(4.4585e-11, first.sigmaC10());
        assertEquals(4.5296e-11, first.sigmaC11());
        assertEquals(5.0724e-11, first.sigmaS11());
        DegreeOneRecord last = r.get(3);
        assertEquals(LocalDateTime.of(2026, 9, 1, 0, 0), last.start());
        assertEquals(-1.417378778e-9, last.c10());
        assertEquals(4.263028038e-10, last.s11());
    }

    @Test
    void tn13RejectsUnpairedRecord() throws IOException {
        String text = Files.readString(GsmReaderTest.resource(TN13), StandardCharsets.UTF_8);
        String line11 = "GRCOF2    1   1 -3.386808564e-10 +4.263028038e-10 +4.5296e-11 +5.0724e-11 20260901.0000 20261001.0000";
        assertTrue(text.contains(line11));
        Path p = tmp.resolve("tn13.txt");
        Files.writeString(p, text.replace(line11, ""), StandardCharsets.UTF_8);
        assertThrows(GsmFormatException.class, () -> Tn13Reader.read(p));
    }

    @Test
    void tn13RequiresEndOfHeader() throws IOException {
        Path p = tmp.resolve("tn13.txt");
        Files.writeString(p, "GRCOF2    1   0 +5.1e-10 +0.0e+00 +4.4e-11 +0.0e+00 20020405.0000 20020501.0000\n",
                StandardCharsets.UTF_8);
        assertThrows(GsmFormatException.class, () -> Tn13Reader.read(p));
    }

    @Test
    void readsTn14() throws IOException {
        List<LowDegreeRecord> r = Tn14Reader.read(GsmReaderTest.resource(TN14));
        assertEquals(5, r.size());
        LowDegreeRecord first = r.get(0);
        assertEquals(52368.0, first.mjdStart());
        assertEquals(52395.0, first.mjdEnd());
        assertEquals(LocalDateTime.of(2002, 4, 4, 0, 0), first.start());
        assertEquals(LocalDateTime.of(2002, 5, 1, 0, 0), first.end());
        assertEquals(-4.8416934147454e-4, first.c20());
        assertEquals(0.1628e-10, first.sigmaC20(), 1e-25);
        assertTrue(Double.isNaN(first.c30()));
        assertTrue(Double.isNaN(first.sigmaC30()));
        // 4 квітня — 1 травня 2002 (27 діб): середина 17 квітня 12:00, 106,5 доби від 1 січня.
        assertEquals(2002.0 + 106.5 / 365.0, first.midYear(), 1e-12);
        LowDegreeRecord withC30 = r.get(3);
        assertEquals(55987.0, withC30.mjdStart());
        assertEquals(9.5721133188837e-7, withC30.c30());
        assertEquals(0.2093e-10, withC30.sigmaC30(), 1e-25);
        assertEquals(61345.0, r.get(4).mjdEnd());
    }

    @Test
    void tn14RejectsWrongFieldCount() throws IOException {
        Path p = tmp.resolve("tn14.txt");
        Files.writeString(p, "Product:\n52368.0 2002.2548  -4.84E-04  1.1585  0.1628 NaN NaN NaN 52395.0\n",
                StandardCharsets.UTF_8);
        assertThrows(GsmFormatException.class, () -> Tn14Reader.read(p));
    }
}
