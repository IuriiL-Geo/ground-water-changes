package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Читання бази EUGM (метадані пунктів, місячні рівні, статичні атрибути) на синтетичних CSV. */
class EugmReaderTest {

    private static final double RAD = Math.PI / 180.0;

    @TempDir
    Path dir;

    private Path write(String name, String text) throws IOException {
        Path p = dir.resolve(name);
        Files.writeString(p, text, StandardCharsets.UTF_8);
        return p;
    }

    private static final String MP_HEADER = "id_mp,region,xutm,yutm,elevation,relatedParty,relatedParty_idMP,"
            + "MPTypeMeasurements,MPType,depth,ScreenLength,RelatedAquifer,AquiferMediaType,AquiferType\n";

    @Test
    void readsPointsWithQuotedFieldsAndGeodeticCoordinates() throws IOException {
        double[] kyiv = Projections.etrsLaeaForward(50.42 * RAD, 30.62 * RAD);
        Path mp = write("EUGM_mp.csv", MP_HEADER
                + "UKR_LVR_1,UKR," + kyiv[0] + "," + kyiv[1] + ",189.52,National Reserve Kyivo-Pecherska Lavra,1,"
                + "quantity,piezometerInBorehole,18.7,,\"Quaternary fluvio-glacial, aquifer\",porous,unconfined\n"
                + "UKR_UGC_151,UKR," + kyiv[0] + "," + kyiv[1] + ",98.5,\"SE \"\"Ukrainian\"\" Geological Company\",151,"
                + "quantity,piezometerInBorehole,,,Bayosky aquifer,porous,confined\n"
                + "DE_1,DE11,4300000,3000000,10,X,1,quantity,well,5,,A,porous,unconfined\n");
        List<EugmReader.Point> pts = EugmReader.readPoints(mp, id -> id.startsWith("UKR"));
        assertEquals(2, pts.size());
        EugmReader.Point p = pts.get(0);
        assertEquals("UKR_LVR_1", p.id());
        assertEquals(50.42, p.latitude(), 1e-7);
        assertEquals(30.62, p.longitude(), 1e-7);
        assertEquals(189.52, p.elevation(), 0.0);
        assertEquals(18.7, p.depth(), 0.0);
        assertEquals("Quaternary fluvio-glacial, aquifer", p.aquifer());
        assertEquals("unconfined", p.aquiferType());
        EugmReader.Point q = pts.get(1);
        assertTrue(Double.isNaN(q.depth()), "порожня глибина → NaN");
        assertEquals("SE \"Ukrainian\" Geological Company", q.provider());
        assertEquals("confined", q.aquiferType());
    }

    private static final String GWL_HEADER = "id_mp,TimeInstant,Value_org,Value,Value_comp,Imputed_value,"
            + "Uncert_imp,SGI,SGI_2002_2021,shift_detected\n";

    @Test
    void readsMonthlyLevelsOfSelectedPointsSortedWithoutGaps() throws IOException {
        Path gwl = write("EUGM_gwl.csv", GWL_HEADER
                + "UKR_CEZ_1 A,2003-02-01,110.5,110.5,110.5,,,0.1,,False\n"
                + "DE_1,2003-01-01,1,1,1,,,0,,False\n"
                + "UKR_CEZ_1 A,2003-01-01,110.2,110.2,110.2,,,0.1,,False\n"
                + "UKR_CEZ_1 A,2003-03-01,999.0,,110.7,110.7,0.2,0.1,,False\n"
                + "UKR_CEZ_2/1,2010-06-01,105.25,105.25,105.25,,,0.3,0.2,False\n");
        Map<String, SortedMap<YearMonth, Double>> lv = EugmReader.readLevels(gwl, Set.of("UKR_CEZ_1 A", "UKR_CEZ_2/1"));
        assertEquals(Set.of("UKR_CEZ_1 A", "UKR_CEZ_2/1"), lv.keySet());
        SortedMap<YearMonth, Double> a = lv.get("UKR_CEZ_1 A");
        assertEquals(List.of(YearMonth.of(2003, 1), YearMonth.of(2003, 2)), List.copyOf(a.keySet()),
                "відсортовано; місяць без Value (лише імпутація) пропущено");
        assertEquals(110.2, a.get(YearMonth.of(2003, 1)), 0.0);
        assertEquals(105.25, lv.get("UKR_CEZ_2/1").get(YearMonth.of(2010, 6)), 0.0);
    }

    @Test
    void levelsRejectBadDateAndMissingColumn() throws IOException {
        Path bad = write("bad.csv", GWL_HEADER + "UKR_X,2003/01/01,1,1,1,,,0,,False\n");
        assertThrows(IOException.class, () -> EugmReader.readLevels(bad, Set.of("UKR_X")));
        Path noValue = write("novalue.csv", "id_mp,TimeInstant,Value_org\nUKR_X,2003-01-01,1\n");
        assertThrows(IOException.class, () -> EugmReader.readLevels(noValue, Set.of("UKR_X")));
        Path midMonth = write("mid.csv", GWL_HEADER + "UKR_X,2003-01-15,1,1,1,,,0,,False\n");
        assertThrows(IOException.class, () -> EugmReader.readLevels(midMonth, Set.of("UKR_X")),
                "EUGM подає місячні значення з датою першого дня місяця");
    }

    @Test
    void readsSelectedStaticColumns() throws IOException {
        Path st = write("static.csv", "id_mp,dem,ihme_level1,ihme_aquif_name\n"
                + "UKR_LVR_1,190,Sand,\"Porous, highly productive\"\n"
                + "DE_1,10,Clay,x\n");
        Map<String, Map<String, String>> s = EugmReader.readStatic(st, Set.of("UKR_LVR_1"),
                List.of("ihme_level1", "ihme_aquif_name"));
        assertEquals(1, s.size());
        assertEquals("Sand", s.get("UKR_LVR_1").get("ihme_level1"));
        assertEquals("Porous, highly productive", s.get("UKR_LVR_1").get("ihme_aquif_name"));
        assertFalse(s.get("UKR_LVR_1").containsKey("dem"));
        assertThrows(IOException.class, () -> EugmReader.readStatic(st, Set.of("UKR_LVR_1"), List.of("nope")));
    }

    @Test
    void csvSplitHandlesQuotesAndEmptyFields() throws IOException {
        assertEquals(List.of("a", "", "b,c", "d\"e", ""), EugmReader.splitCsv("a,,\"b,c\",\"d\"\"e\","));
        assertThrows(IOException.class, () -> EugmReader.splitCsv("a,\"b"));
    }
}
