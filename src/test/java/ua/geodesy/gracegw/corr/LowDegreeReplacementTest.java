package ua.geodesy.gracegw.corr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.io.DecimalYear;
import ua.geodesy.gracegw.io.DegreeOneRecord;
import ua.geodesy.gracegw.io.GsmFile;
import ua.geodesy.gracegw.io.LowDegreeRecord;
import ua.geodesy.gracegw.io.TideSystem;
import ua.geodesy.gracegw.sh.ShCoefficients;

/** Заміна C̄20, C̄30 з TN-14 і додавання степеня 1 з TN-13. */
class LowDegreeReplacementTest {

    private static LocalDateTime t(int y, int m, int d) {
        return LocalDateTime.of(y, m, d, 0, 0);
    }

    /** Файл GSM із C̄20 = −4,8e-4, C̄30 = 9,5e-7, C̄22 = 2,4e-6, без степеня 1. */
    static GsmFile gsm(String mission, LocalDateTime start, LocalDateTime end) {
        ShCoefficients c = new ShCoefficients(4);
        c.setC(0, 0, 1.0);
        c.setC(2, 0, -4.8e-4);
        c.setC(3, 0, 9.5e-7);
        c.setC(2, 2, 2.4e-6);
        return new GsmFile("GSM-2_test_" + mission, "UTCSR", mission, "BA01", "0600", 3.986004415e14, 6378136.3,
                TideSystem.ZERO_TIDE, 4, start, end, DecimalYear.of(DecimalYear.midpoint(start, end)), List.of(),
                c, new ShCoefficients(4));
    }

    static LowDegreeRecord tn14(LocalDateTime start, LocalDateTime end, double c20, double c30) {
        return new LowDegreeRecord(0, 1, start, end, DecimalYear.of(DecimalYear.midpoint(start, end)),
                c20, 1e-11, c30, Double.isNaN(c30) ? Double.NaN : 1e-11);
    }

    static DegreeOneRecord tn13(LocalDateTime start, LocalDateTime end, double c10, double c11, double s11) {
        return new DegreeOneRecord(start, end, DecimalYear.of(DecimalYear.midpoint(start, end)),
                c10, c11, s11, 1e-11, 1e-11, 1e-11);
    }

    private static final C30Policy POLICY = C30Policy.loomis2020();

    @Test
    void replacesC20AndAddsDegreeOne() {
        // Межі TN зсунуті на добу відносно GSM, як у CSR.
        var r = new LowDegreeReplacement(
                List.of(tn14(t(2005, 1, 1), t(2005, 2, 1), -4.84e-4, Double.NaN),
                        tn14(t(2005, 2, 1), t(2005, 3, 1), -4.85e-4, Double.NaN)),
                List.of(tn13(t(2005, 1, 1), t(2005, 2, 1), 1e-10, 2e-10, 3e-10),
                        tn13(t(2005, 2, 1), t(2005, 3, 1), 4e-10, 5e-10, 6e-10)),
                POLICY);
        GsmFile f = gsm("GRAC", t(2005, 1, 2), t(2005, 2, 2));
        LowDegreeReplacement.Result res = r.apply(f);
        ShCoefficients c = res.coefficients();
        assertEquals(-4.84e-4, c.c(2, 0), 0);
        assertEquals(9.5e-7, c.c(3, 0), 0);
        assertFalse(res.c30Replaced());
        assertEquals(1e-10, c.c(1, 0), 0);
        assertEquals(2e-10, c.c(1, 1), 0);
        assertEquals(3e-10, c.s(1, 1), 0);
        assertEquals(2.4e-6, c.c(2, 2), 0);
        assertEquals(1.0, c.c(0, 0), 0);
        assertEquals(t(2005, 1, 1), res.tn14().start());
        assertEquals(t(2005, 1, 1), res.tn13().start());
        // Вхідний файл не змінено.
        assertEquals(-4.8e-4, f.coefficients().c(2, 0), 0);
    }

    @Test
    void c30ReplacedForGraceFromAugust2016AndForGraceFo() {
        var tn14s = List.of(tn14(t(2016, 7, 1), t(2016, 8, 1), -4.84e-4, 9.6e-7),
                tn14(t(2016, 8, 1), t(2016, 9, 1), -4.84e-4, 9.7e-7),
                tn14(t(2019, 1, 1), t(2019, 2, 1), -4.84e-4, 9.8e-7));
        var tn13s = List.of(tn13(t(2016, 7, 1), t(2016, 8, 1), 0, 0, 0),
                tn13(t(2016, 8, 1), t(2016, 9, 1), 0, 0, 0), tn13(t(2019, 1, 1), t(2019, 2, 1), 0, 0, 0));
        var r = new LowDegreeReplacement(tn14s, tn13s, POLICY);
        var july = r.apply(gsm("GRAC", t(2016, 7, 1), t(2016, 8, 1)));
        assertFalse(july.c30Replaced());
        assertEquals(9.5e-7, july.coefficients().c(3, 0), 0);
        var august = r.apply(gsm("GRAC", t(2016, 8, 8), t(2016, 9, 4)));
        assertTrue(august.c30Replaced());
        assertEquals(9.7e-7, august.coefficients().c(3, 0), 0);
        var fo = r.apply(gsm("GRFO", t(2019, 1, 1), t(2019, 2, 1)));
        assertTrue(fo.c30Replaced());
        assertEquals(9.8e-7, fo.coefficients().c(3, 0), 0);
    }

    @Test
    void c30RequiredButMissingIsError() {
        var r = new LowDegreeReplacement(List.of(tn14(t(2018, 6, 1), t(2018, 7, 1), -4.84e-4, Double.NaN)),
                List.of(tn13(t(2018, 6, 1), t(2018, 7, 1), 0, 0, 0)), POLICY);
        assertThrows(MissingTechnicalNoteException.class, () -> r.apply(gsm("GRFO", t(2018, 6, 1), t(2018, 7, 1))));
    }

    @Test
    void monthWithoutTn13IsReported() {
        var r = new LowDegreeReplacement(List.of(tn14(t(2026, 10, 1), t(2026, 11, 1), -4.84e-4, 9.6e-7)),
                List.of(tn13(t(2026, 9, 1), t(2026, 10, 1), 0, 0, 0)), POLICY);
        var e = assertThrows(MissingTechnicalNoteException.class,
                () -> r.apply(gsm("GRFO", t(2026, 10, 1), t(2026, 11, 1))));
        assertTrue(e.getMessage().contains("TN-13"), e.getMessage());
        assertTrue(e.getMessage().contains("GSM-2_test_GRFO"), e.getMessage());
    }

    @Test
    void smallOverlapIsNotAMatch() {
        // Запис TN покриває лише 3 доби з 31: це не той місяць.
        var r = new LowDegreeReplacement(List.of(tn14(t(2005, 1, 29), t(2005, 2, 28), -4.84e-4, Double.NaN)),
                List.of(tn13(t(2005, 1, 1), t(2005, 2, 1), 0, 0, 0)), POLICY);
        assertThrows(MissingTechnicalNoteException.class, () -> r.apply(gsm("GRAC", t(2005, 1, 1), t(2005, 2, 1))));
    }

    @Test
    void largestOverlapWins() {
        var r = new LowDegreeReplacement(
                List.of(tn14(t(2011, 12, 1), t(2012, 1, 1), -1e-4, Double.NaN),
                        tn14(t(2011, 12, 13), t(2012, 1, 12), -2e-4, Double.NaN)),
                List.of(tn13(t(2011, 12, 13), t(2012, 1, 12), 0, 0, 0)), POLICY);
        var res = r.apply(gsm("GRAC", t(2011, 12, 13), t(2012, 1, 12)));
        assertEquals(-2e-4, res.coefficients().c(2, 0), 0);
    }

    @Test
    void policyDates() {
        assertEquals(LocalDate.of(2016, 8, 1), POLICY.graceFrom());
        assertTrue(POLICY.replace("GRFO", t(2018, 6, 15)));
        assertFalse(POLICY.replace("GRAC", t(2016, 7, 31)));
        assertTrue(POLICY.replace("GRAC", t(2016, 8, 1)));
        assertThrows(IllegalArgumentException.class, () -> POLICY.replace("XXXX", t(2016, 8, 1)));
    }
}
