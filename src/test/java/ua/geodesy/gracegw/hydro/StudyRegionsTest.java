package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.geodesy.gracegw.hydro.PolygonTest.ring;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.io.ShapefileReader.ShapeRecord;
import ua.geodesy.gracegw.sh.GeographicGrid;

/** Вибір областей за кодом ISO 3166-2 (Natural Earth admin-1) і групи областей для гіпотези Г3. */
class StudyRegionsTest {

    private static ShapeRecord record(int k, String iso, String adm0) {
        return new ShapeRecord(k, List.<double[][]>of(ring(k, 0, k + 1, 0, k + 1, 1, k, 1, k, 0)),
                Map.of(StudyRegions.NE_ISO_3166_2, iso, StudyRegions.NE_COUNTRY_CODE_ADMIN1, adm0));
    }

    private static final List<ShapeRecord> SAMPLE = List.of(record(0, "UA-05", "UKR"), record(1, "UA-43", "RUS"),
            record(2, "UA-51", "UKR"), record(3, "PL-LU", "POL"));

    @Test
    void selectionUsesOnlyIsoCodeNotCountryAttribute() {
        // UA-43 (тимчасово окупована АР Крим) має в Natural Earth admin-1 атрибут країни RUS, що не відповідає
        // міжнародно-правовому статусу території; вибір за кодом ISO 3166-2
        // все одно повертає його, бо атрибут країни не використовується.
        List<Polygon> p = StudyRegions.select(SAMPLE, List.of("UA-05", "UA-43"));
        assertEquals(2, p.size());
        assertEquals(0.0, p.get(0).west(), 0.0);
        assertEquals(1.0, p.get(1).west(), 0.0);
    }

    @Test
    void countryCodeComesFromIsoCodeOfContainingOblast() {
        // Країна — префікс коду ISO 3166-2 області, а не атрибут країни: UA-43 (АР Крим, атрибут RUS) → UA.
        List<ShapeRecord> recs = List.of(record(1, "UA-43", "RUS"), record(3, "PL-LU", "POL"),
                record(5, "RU-BEL", "RUS"));
        double[][] pts = {{1.5, 0.5}, {3.5, 0.5}, {5.5, 0.5}, {7.5, 0.5}};
        List<String> c = StudyRegions.countryCodes(recs, pts);
        assertEquals(java.util.Arrays.asList("UA", "PL", "RU", null), c);
    }

    @Test
    void isoCodesAreFullCodesOfContainingOblast() {
        List<ShapeRecord> recs = List.of(record(1, "UA-43", "RUS"), record(3, "PL-LU", "POL"));
        double[][] pts = {{1.5, 0.5}, {3.5, 0.5}, {7.5, 0.5}};
        assertEquals(java.util.Arrays.asList("UA-43", "PL-LU", null), StudyRegions.isoCodes(recs, pts));
    }

    @Test
    void missingCodeIsAnError() {
        assertThrows(IllegalArgumentException.class, () -> StudyRegions.select(SAMPLE, List.of("UA-05", "UA-99")));
    }

    @Test
    void groupsAreDisjointAndCrimeaVariantExtendsSouth() {
        Map<String, List<String>> g = HydroConstants.OBLAST_GROUPS;
        List<String> central = g.get(StudyRegions.CENTRAL);
        List<String> south = g.get(StudyRegions.SOUTH);
        List<String> southCrimea = g.get(StudyRegions.SOUTH_CRIMEA);
        assertEquals(5, central.size());
        assertEquals(4, south.size());
        assertTrue(southCrimea.containsAll(south));
        assertTrue(southCrimea.containsAll(List.of("UA-43", "UA-40")));
        assertTrue(central.stream().noneMatch(southCrimea::contains));
    }

    @Test
    void oblastMaskIsClippedToCountry() {
        // «Країна» — квадрат 0…2 × 0…1; область UA-51 (2…3) лежить поза нею, тож перетин порожній.
        GeographicGrid grid = GeographicGrid.regular(-0.5, 1.5, -0.5, 3.5, 0.5);
        List<Polygon> country = List.of(Polygon.of(List.<double[][]>of(ring(0, 0, 2, 0, 2, 1, 0, 1, 0, 0))));
        RegionMask inside = RegionMask.of(grid, 10, StudyRegions.select(SAMPLE, List.of("UA-05")), country);
        RegionMask outside = RegionMask.of(grid, 10, StudyRegions.select(SAMPLE, List.of("UA-51")), country);
        RegionMask unclipped = RegionMask.of(grid, 10, StudyRegions.select(SAMPLE, List.of("UA-05")));
        assertEquals(unclipped.area(), inside.area(), 1e-6 * unclipped.area());
        assertEquals(0.0, outside.area(), 0.0);
    }
}
