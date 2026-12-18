package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.geodesy.gracegw.sh.ShCoefficients;

/**
 * Тести читання GSM Level-2 на скорочених (до степеня 4) уривках справжніх файлів CSR, JPL, GFZ
 * (src/test/resources/io).
 */
class GsmReaderTest {

    static final String CSR = "GSM-2_2026274-2026304_GRFO_UTCSR_BA01_0603.txt";
    static final String CSR_GZ = "GSM-2_2026274-2026304_GRFO_UTCSR_BA01_0603.gz";
    static final String JPL = "GSM-2_2026244-2026273_GRFO_JPLEM_BA01_0603.txt";
    static final String GFZ = "GSM-2_2026274-2026304_GRFO_GFZOP_BB01_0603.txt";
    static final String GRACE = "GSM-2_2002095-2002120_GRAC_UTCSR_BA01_0600.txt";

    @TempDir
    Path tmp;

    static Path resource(String name) {
        try {
            return Path.of(GsmReaderTest.class.getResource("/io/" + name).toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void readsCsrHeaderAndCoefficients() throws IOException {
        GsmFile f = GsmReader.read(resource(CSR));
        assertEquals("UTCSR", f.centre());
        assertEquals("GRFO", f.mission());
        assertEquals("BA01", f.product());
        assertEquals("0603", f.release());
        assertEquals(3.986004415e14, f.gm());
        assertEquals(6378136.3, f.radius());
        assertEquals(TideSystem.ZERO_TIDE, f.tideSystem());
        assertEquals(4, f.maxDegree());
        ShCoefficients x = f.coefficients();
        assertEquals(1.0, x.c(0, 0));
        assertEquals(-0.484169369720e-3, x.c(2, 0));
        assertEquals(-0.617668282129e-9, x.c(2, 1));
        assertEquals(0.157467227471e-8, x.s(2, 1));
        assertEquals(-0.188409846677e-6, x.c(4, 4));
        assertEquals(0.308808588342e-6, x.s(4, 4));
        ShCoefficients sigma = f.sigmas();
        assertEquals(0.1546e-12, sigma.c(2, 0));
        assertEquals(0.2539e-12, sigma.s(4, 4));
        assertEquals(LocalDateTime.of(2026, 10, 1, 0, 0), f.start());
        assertEquals(LocalDateTime.of(2026, 11, 1, 0, 0), f.end());
        assertEquals(2026.0 + 288.5 / 365.0, f.midYear(), 1e-12);
        assertTrue(f.unusedDays().isEmpty());
    }

    @Test
    void readsGacFileWithDegreesZeroAndOne() throws IOException {
        // Фрагмент справжнього файлу GAC (AOD1B RL06, GFZ, жовтень 2026), обрізаний до степеня 4.
        GsmFile f = GsmReader.read(resource("GAC-2_2026274-2026304_GRFO_GFZOP_BC01_0603.txt"));
        assertEquals("GFZOP", f.centre());
        assertEquals("BC01", f.product());
        assertEquals(4, f.maxDegree());
        assertEquals(6378136.46, f.radius());
        assertEquals(TideSystem.UNKNOWN, f.tideSystem());
        assertEquals(0.145148782013e-9, f.coefficients().c(0, 0));
        assertEquals(0.267311056532e-9, f.coefficients().c(1, 0));
        assertEquals(0.760648299518e-10, f.coefficients().s(1, 1));
        assertEquals(0.106667112180e-9, f.coefficients().s(2, 1));
        assertEquals(LocalDateTime.of(2026, 10, 1, 0, 0), f.start());
        assertEquals(LocalDateTime.of(2026, 11, 1, 0, 0), f.end());
    }

    @Test
    void jplMissingLowDegreesAreZero() throws IOException {
        GsmFile f = GsmReader.read(resource(JPL));
        assertEquals("JPLEM", f.centre());
        assertEquals(TideSystem.ZERO_TIDE, f.tideSystem());
        ShCoefficients x = f.coefficients();
        assertEquals(0.0, x.c(0, 0));
        assertEquals(0.0, x.c(1, 0));
        assertEquals(0.0, x.c(1, 1));
        assertEquals(-4.84169570641e-4, x.c(2, 0));
        assertEquals(1.60949633431e-9, x.s(2, 1));
        assertEquals(2.0049e-12, f.sigmas().s(2, 1));
        // 1–30 вересня (кінець виключний — 1 жовтня): середина 16 вересня 00:00, 258 діб від 1 січня.
        assertEquals(LocalDateTime.of(2026, 10, 1, 0, 0), f.end());
        assertEquals(2026.0 + 258.0 / 365.0, f.midYear(), 1e-12);
    }

    @Test
    void gfzHasOwnRadiusAndTideFreeSystem() throws IOException {
        GsmFile f = GsmReader.read(resource(GFZ));
        assertEquals("GFZOP", f.centre());
        assertEquals("BB01", f.product());
        assertEquals(6378136.46, f.radius());
        assertEquals(3.986004415e14, f.gm());
        assertEquals(TideSystem.TIDE_FREE, f.tideSystem());
        assertEquals(-0.484165246967e-3, f.coefficients().c(2, 0));
        assertEquals(0.957032243725e-6, f.coefficients().c(3, 0));
    }

    @Test
    void graceFileWithUnusedDays() throws IOException {
        GsmFile f = GsmReader.read(resource(GRACE));
        assertEquals("GRAC", f.mission());
        assertEquals("0600", f.release());
        assertEquals(List.of(LocalDate.of(2002, 4, 10), LocalDate.of(2002, 4, 11), LocalDate.of(2002, 4, 28)),
                f.unusedDays());
        assertEquals(LocalDateTime.of(2002, 4, 5, 0, 0), f.start());
        assertEquals(LocalDateTime.of(2002, 5, 1, 0, 0), f.end());
        // 5 квітня — 1 травня (26 діб): середина 18 квітня 00:00, 107 діб від 1 січня.
        assertEquals(2002.0 + 107.0 / 365.0, f.midYear(), 1e-12);
    }

    @Test
    void gzipAndPlainTextGiveSameResult() throws IOException {
        GsmFile a = GsmReader.read(resource(CSR));
        GsmFile b = GsmReader.read(resource(CSR_GZ));
        for (int n = 0; n <= 4; n++) {
            for (int m = 0; m <= n; m++) {
                assertEquals(a.coefficients().c(n, m), b.coefficients().c(n, m));
                assertEquals(a.coefficients().s(n, m), b.coefficients().s(n, m));
            }
        }
        assertEquals(a.midYear(), b.midYear());
    }

    @Test
    void returnedCoefficientsAreCopies() throws IOException {
        GsmFile f = GsmReader.read(resource(CSR));
        f.coefficients().setC(2, 0, 0.0);
        assertEquals(-0.484169369720e-3, f.coefficients().c(2, 0));
    }

    // ---------- Пошкоджені файли ----------

    private Path corrupted(String replaceWhat, String replaceWith) throws IOException {
        String text = Files.readString(resource(CSR), StandardCharsets.UTF_8);
        assertTrue(text.contains(replaceWhat), "зразок має містити: " + replaceWhat);
        Path p = tmp.resolve(CSR);
        Files.writeString(p, text.replace(replaceWhat, replaceWith), StandardCharsets.UTF_8);
        return p;
    }

    private static final String LINE_31 =
            "GRCOF2    3    1 0.203039957007E-05 0.248278407526E-06 0.1652E-12 0.1852E-12 20261001.0000 20261101.0000 yynn\n";

    @Test
    void rejectsDuplicateCoefficient() throws IOException {
        Path p = corrupted(LINE_31, LINE_31 + LINE_31);
        assertThrows(GsmFormatException.class, () -> GsmReader.read(p));
    }

    @Test
    void rejectsMissingCoefficient() throws IOException {
        Path p = corrupted(LINE_31, "");
        assertThrows(GsmFormatException.class, () -> GsmReader.read(p));
    }

    @Test
    void rejectsOrderAboveDegree() throws IOException {
        Path p = corrupted(LINE_31, LINE_31.replace("GRCOF2    3    1", "GRCOF2    3    4"));
        assertThrows(GsmFormatException.class, () -> GsmReader.read(p));
    }

    @Test
    void rejectsDegreeAboveHeader() throws IOException {
        Path p = corrupted(LINE_31, LINE_31 + LINE_31.replace("GRCOF2    3    1", "GRCOF2    5    1"));
        assertThrows(GsmFormatException.class, () -> GsmReader.read(p));
    }

    @Test
    void rejectsInconsistentDates() throws IOException {
        Path p = corrupted(LINE_31, LINE_31.replace("20261101.0000", "20261102.0000"));
        assertThrows(GsmFormatException.class, () -> GsmReader.read(p));
    }

    @Test
    void rejectsMissingGm() throws IOException {
        Path p = corrupted("      value               : 3.9860044150E+14\n", "");
        assertThrows(GsmFormatException.class, () -> GsmReader.read(p));
    }

    @Test
    void rejectsDatesInconsistentWithFileName() throws IOException {
        String text = Files.readString(resource(CSR), StandardCharsets.UTF_8);
        Path p = tmp.resolve("GSM-2_2026275-2026304_GRFO_UTCSR_BA01_0603.txt");
        Files.writeString(p, text, StandardCharsets.UTF_8);
        assertThrows(GsmFormatException.class, () -> GsmReader.read(p));
    }

    @Test
    void acceptsFractionalDaysWithinNamedDays() throws IOException {
        // Як у GFZ RL06 (GRACE): у колонках дат — момент першого й останнього вимірювання,
        // наприклад 20020405.1516 (03:38) і 20020430.1724; дні мають збігатися з назвою.
        String text = Files.readString(resource(CSR), StandardCharsets.UTF_8)
                .replace("20261001.0000 20261101.0000", "20261001.1500 20261031.2500");
        Path p = tmp.resolve(CSR);
        Files.writeString(p, text, StandardCharsets.UTF_8);
        GsmFile f = GsmReader.read(p);
        assertEquals(LocalDateTime.of(2026, 10, 1, 3, 36), f.start());
        assertEquals(LocalDateTime.of(2026, 10, 31, 6, 0), f.end());
        assertEquals(DecimalYear.of(DecimalYear.midpoint(f.start(), f.end())), f.midYear());

        // Дробовий кінець в іншому дні, ніж у назві, — помилка.
        String bad = text.replace("20261031.2500", "20261030.2500");
        Files.writeString(p, bad, StandardCharsets.UTF_8);
        assertThrows(GsmFormatException.class, () -> GsmReader.read(p));
    }

    @Test
    void unknownTideFlag() throws IOException {
        Path p = corrupted("inclusive", "permanent tide status unknown");
        assertEquals(TideSystem.UNKNOWN, GsmReader.read(p).tideSystem());
    }

    @Test
    void acceptsFortranExponent() throws IOException {
        Path p = corrupted("0.203039957007E-05", "0.203039957007D-05");
        assertEquals(0.203039957007e-5, GsmReader.read(p).coefficients().c(3, 1));
    }
}
