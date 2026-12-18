package ua.geodesy.gracegw.corr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.MonthlySelection.OverlapPolicy;
import ua.geodesy.gracegw.io.DegreeOneRecord;
import ua.geodesy.gracegw.io.GsmFile;
import ua.geodesy.gracegw.io.LowDegreeRecord;
import ua.geodesy.gracegw.sh.ShCoefficients;

/** Повний ланцюжок поправок на синтетичних місяцях. */
class CorrectedSeriesTest {

    private static final ReferencePeriod REF = new ReferencePeriod(2004.0, 2009.999);

    private static LocalDateTime t(int y, int m) {
        return LocalDateTime.of(y, m, 1, 0, 0);
    }

    /** Місяці 2004-01…2010-12 (GRACE) без TN-13 для грудня 2010 р. */
    private static CorrectedSeries.Series build(GiaModel gia) {
        List<GsmFile> files = new ArrayList<>();
        List<LowDegreeRecord> tn14 = new ArrayList<>();
        List<DegreeOneRecord> tn13 = new ArrayList<>();
        for (YearMonth m = YearMonth.of(2004, 1); !m.isAfter(YearMonth.of(2010, 12)); m = m.plusMonths(1)) {
            LocalDateTime a = m.atDay(1).atStartOfDay();
            LocalDateTime b = m.plusMonths(1).atDay(1).atStartOfDay();
            files.add(LowDegreeReplacementTest.gsm("GRAC", a, b));
            tn14.add(LowDegreeReplacementTest.tn14(a, b, -4.84e-4 + 1e-11 * m.getMonthValue(), Double.NaN));
            if (!m.equals(YearMonth.of(2010, 12))) {
                tn13.add(LowDegreeReplacementTest.tn13(a, b, 1e-10 * m.getMonthValue(), 0, 0));
            }
        }
        var ldr = new LowDegreeReplacement(tn14, tn13, C30Policy.loomis2020());
        return CorrectedSeries.build(files, ldr, gia, REF, OverlapPolicy.LARGEST_OVERLAP);
    }

    @Test
    void anomaliesHaveZeroMeanOverReferencePeriod() {
        CorrectedSeries.Series s = build(null);
        assertEquals(83, s.months().size());
        assertTrue(s.log().stream().anyMatch(l -> l.contains("TN-13")), s.log().toString());
        double c20 = 0;
        double c10 = 0;
        int n = 0;
        for (CorrectedSeries.Month m : s.months()) {
            if (REF.contains(m.midYear())) {
                c20 += m.anomalies().c(2, 0);
                c10 += m.anomalies().c(1, 0);
                n++;
            }
        }
        assertEquals(72, n);
        assertEquals(0.0, c20 / n, 1e-18);
        assertEquals(0.0, c10 / n, 1e-20);
        // Сезонний хід C̄20 з TN-14 зберігся в аномаліях: січень − липень = −6e-11.
        assertEquals(-6e-11, s.months().get(0).anomalies().c(2, 0) - s.months().get(6).anomalies().c(2, 0), 1e-18);
        // Середнє поле містить C̄00 = 1 і C̄22 з GSM.
        assertEquals(1.0, s.meanField().c(0, 0), 0);
        assertEquals(2.4e-6, s.meanField().c(2, 2), 1e-20);
    }

    @Test
    void giaTrendRemovedAndMeanUnaffected() {
        ShCoefficients rate = new ShCoefficients(4);
        rate.setC(2, 1, 1e-11);
        GiaModel gia = new GiaModel(rate, 3.986004415e14, 6378136.3);
        CorrectedSeries.Series with = build(gia);
        CorrectedSeries.Series without = build(null);
        double tRef = 0;
        int n = 0;
        for (CorrectedSeries.Month m : with.months()) {
            if (REF.contains(m.midYear())) {
                tRef += m.midYear();
                n++;
            }
        }
        tRef /= n;
        for (int k = 0; k < with.months().size(); k++) {
            CorrectedSeries.Month m = with.months().get(k);
            double diff = m.anomalies().c(2, 1) - without.months().get(k).anomalies().c(2, 1);
            // Різниця = −Ċ·(t − t̄), t̄ — середній момент місяців опорного періоду; від t₀ не залежить.
            assertEquals(-1e-11 * (m.midYear() - tRef), diff, 1e-22);
        }
    }

    @Test
    void mixedCentresAreRejected() {
        LocalDateTime a = t(2005, 1);
        LocalDateTime b = t(2005, 2);
        GsmFile f1 = LowDegreeReplacementTest.gsm("GRAC", a, b);
        GsmFile f2 = new GsmFile("x", "JPLEM", "GRAC", "BA01", "0600", f1.gm(), f1.radius(), f1.tideSystem(), 4,
                t(2005, 2), t(2005, 3), 2005.12, List.of(), f1.coefficients(), f1.sigmas());
        var ldr = new LowDegreeReplacement(List.of(), List.of(), C30Policy.loomis2020());
        assertThrows(IllegalArgumentException.class,
                () -> CorrectedSeries.build(List.of(f1, f2), ldr, null, REF, OverlapPolicy.LARGEST_OVERLAP));
    }
}
