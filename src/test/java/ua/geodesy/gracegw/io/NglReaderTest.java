package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Читання рядів NGL: tenv3, перелік станцій DataHoldings.txt, стрибки steps.txt (зразки справжніх рядків). */
class NglReaderTest {

    @TempDir
    Path tmp;

    private Path write(String name, String... lines) throws IOException {
        return Files.writeString(tmp.resolve(name), String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    }

    private static final String TENV3_HEADER = "site YYMMMDD yyyy.yyyy __MJD week d reflon _e0(m) __east(m) ____n0(m)"
            + " _north(m) u0(m) ____up(m) _ant(m) sig_e(m) sig_n(m) sig_u(m) __corr_en __corr_eu __corr_nu"
            + " _latitude(deg) _longitude(deg) __height(m)";

    @Test
    void readsTenv3HeightAndSigma() throws IOException {
        Path p = write("GLSV.tenv3", TENV3_HEADER,
                "GLSV 97DEC09 1997.9384 50791  935 2   30.5   -232 -0.663353   5581355  0.943042   226  0.318553"
                        + "  0.0000 0.001040 0.001527 0.004673  0.028319 -0.026543 -0.049359  50.3641820119"
                        + " -329.5032699156   226.31855",
                "GLSV 97DEC10 1997.9411 50792  935 3   30.5   -232 -0.664287   5581355  0.940228   226  0.326881"
                        + "  0.0000 0.001048 0.001498 0.004490  0.099080 -0.093898 -0.177815  50.3641819866"
                        + " -329.5032699287   226.32688");
        NglReader.Tenv3 s = NglReader.readTenv3(p);
        assertEquals("GLSV", s.site());
        assertEquals(2, s.mjd().length);
        assertEquals(50791.0, s.mjd()[0]);
        // висота = u0 + up: 226 + 0,318553 м
        assertEquals(226.318553, s.upMetres()[0], 1e-9);
        assertEquals(226.326881, s.upMetres()[1], 1e-9);
        assertEquals(0.004673, s.sigmaUpMetres()[0], 1e-12);
        assertEquals(50.36418, s.latitude(), 1e-5);
        // довгота −329,503° → 30,497° сх. д.
        assertEquals(30.49673, s.longitude(), 1e-5);
    }

    @Test
    void emptyOrForeignFileIsAnError() throws IOException {
        Path p = write("X.tenv3", "<html>Not found</html>");
        assertThrows(IOException.class, () -> NglReader.readTenv3(p));
    }

    @Test
    void readsDataHoldings() throws IOException {
        Path p = write("DataHoldings.txt",
                "Sta  Lat(deg)   Long(deg) Hgt(m)  X(m)           Y(m)         Z(m)          Dtbeg      Dtend      Dtmod"
                        + "      NumSol StaOrigName",
                "GLSV  50.3642    30.4967  226.319  3512888.9580  2068979.8925  4888903.2033 1997-12-09 2026-10-27"
                        + " 2026-11-03  10240",
                "0ABI  68.3543    18.8164  431.388  2233557.4175   761080.4273  5906186.1144 2009-06-11 2026-11-14"
                        + " 2026-11-21   6178 ABISKO");
        List<NglReader.Station> st = NglReader.readHoldings(p);
        assertEquals(2, st.size());
        NglReader.Station g = st.get(0);
        assertEquals("GLSV", g.site());
        assertEquals(50.3642, g.latitude());
        assertEquals(30.4967, g.longitude());
        assertEquals(LocalDate.of(1997, 12, 9), g.begin());
        assertEquals(LocalDate.of(2026, 10, 27), g.end());
        assertEquals(10240, g.solutions());
    }

    @Test
    void readsEquipmentAndEarthquakeSteps() throws IOException {
        Path p = write("steps.txt",
                "GLSV  08JUN19  1  Antenna_Type_Changed",
                "GLSV  13FEB05  1  Receiver_Make_and_Model_Changed",
                "0ARJ  96JUN28  1  Radome_Type_Changed",
                "GLSV  09JAN03  2  0.0123  45.67  5.4  us2009abcd");
        Map<String, List<NglReader.Step>> m = NglReader.readSteps(p);
        List<NglReader.Step> g = m.get("GLSV");
        assertEquals(3, g.size());
        assertEquals(LocalDate.of(2008, 6, 19), g.get(0).date());
        assertEquals(NglReader.StepType.EQUIPMENT, g.get(0).type());
        assertEquals(NglReader.StepType.EARTHQUAKE, g.get(2).type());
        assertEquals(LocalDate.of(1996, 6, 28), m.get("0ARJ").get(0).date(), "дворозрядний рік ≥ 80 — XX ст.");
        assertTrue(g.get(1).note().startsWith("Receiver"));
    }
}
