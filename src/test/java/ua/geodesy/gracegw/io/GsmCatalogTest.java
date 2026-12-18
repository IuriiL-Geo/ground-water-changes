package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Тести розбору назв GSM і переліку файлів у каталозі. */
class GsmCatalogTest {

    @TempDir
    Path dir;

    @Test
    void parsesFileName() {
        GsmFileName n = GsmFileName.parse(Path.of("GSM-2_2026274-2026304_GRFO_UTCSR_BA01_0603.gz"));
        assertEquals(LocalDate.of(2026, 10, 1), n.start());
        assertEquals(LocalDate.of(2026, 10, 31), n.endInclusive());
        assertEquals("GRFO", n.mission());
        assertEquals("UTCSR", n.centre());
        assertEquals("BA01", n.product());
        assertEquals("0603", n.release());
        // Межа років: 2002-358 — 2003-020.
        GsmFileName w = GsmFileName.parse(Path.of("GSM-2_2002358-2003020_GRAC_JPLEM_BB01_0600.txt"));
        assertEquals(LocalDate.of(2002, 12, 24), w.start());
        assertEquals(LocalDate.of(2003, 1, 20), w.endInclusive());
        assertThrows(IllegalArgumentException.class, () -> GsmFileName.parse(Path.of("GAC-2_2026274-2026304_GRFO_UTCSR_BC01_0603.gz")));
    }

    @Test
    void parsesGacFileNameOnlyWhenAsked() {
        Path gac = Path.of("GAC-2_2026274-2026304_GRFO_GFZOP_BC01_0603.gz");
        GsmFileName n = GsmFileName.parse(gac, GsmFileName.Kind.GAC);
        assertEquals(GsmFileName.Kind.GAC, n.kind());
        assertEquals("GFZOP", n.centre());
        assertEquals("BC01", n.product());
        assertEquals(LocalDate.of(2026, 10, 1), n.start());
        assertEquals(GsmFileName.Kind.GSM,
                GsmFileName.parse(Path.of("GSM-2_2026274-2026304_GRFO_UTCSR_BA01_0603.gz")).kind());
        assertEquals(GsmFileName.Kind.GAC, GsmFileName.parseAny(gac).kind());
        assertThrows(IllegalArgumentException.class,
                () -> GsmFileName.parse(Path.of("GSM-2_2026274-2026304_GRFO_UTCSR_BA01_0603.gz"), GsmFileName.Kind.GAC));
    }

    @Test
    void listsGacFilesSeparately() throws IOException {
        for (String name : List.of(
                "GAC-2_2026274-2026304_GRFO_GFZOP_BC01_0603.gz",
                "GAC-2_2026244-2026273_GRFO_GFZOP_BC01_0603.gz",
                "GSM-2_2026244-2026273_GRFO_GFZOP_BB01_0603.gz")) {
            Files.createFile(dir.resolve(name));
        }
        List<GsmFileName> gac = GsmCatalog.list(dir, GsmFileName.Kind.GAC, null, null);
        assertEquals(2, gac.size());
        assertEquals(LocalDate.of(2026, 9, 1), gac.get(0).start());
        assertEquals(1, GsmCatalog.list(dir, null, null).size(), "без типу — лише GSM");
    }

    @Test
    void listsFiltersAndSorts() throws IOException {
        for (String name : List.of(
                "GSM-2_2026274-2026304_GRFO_UTCSR_BA01_0603.gz",
                "GSM-2_2026244-2026273_GRFO_UTCSR_BA01_0603.gz",
                "GSM-2_2026244-2026273_GRFO_UTCSR_BB01_0603.gz",
                "GSM-2_2026244-2026273_GRFO_GFZOP_BB01_0603.gz",
                "GAC-2_2026244-2026273_GRFO_UTCSR_BC01_0603.gz",
                "readme.txt")) {
            Files.createFile(dir.resolve(name));
        }
        List<GsmFileName> csr60 = GsmCatalog.list(dir, "UTCSR", "BA01");
        assertEquals(2, csr60.size());
        assertEquals(LocalDate.of(2026, 9, 1), csr60.get(0).start());
        assertEquals(LocalDate.of(2026, 10, 1), csr60.get(1).start());
        assertEquals(4, GsmCatalog.list(dir, null, null).size());
        assertEquals(2, GsmCatalog.list(dir, null, "BB01").size());
        assertEquals(dir.resolve("GSM-2_2026244-2026273_GRFO_UTCSR_BA01_0603.gz"), csr60.get(0).path());
    }

    @Test
    void reportsOverlappingIntervals() {
        List<GsmFileName> files = List.of(
                GsmFileName.parse(Path.of("GSM-2_2018295-2018313_GRFO_UTCSR_BA01_0603.gz")),
                GsmFileName.parse(Path.of("GSM-2_2018305-2018334_GRFO_UTCSR_BA01_0603.gz")),
                GsmFileName.parse(Path.of("GSM-2_2018335-2018365_GRFO_UTCSR_BA01_0603.gz")));
        List<String> overlaps = GsmCatalog.overlaps(files);
        assertEquals(1, overlaps.size());
    }
}
