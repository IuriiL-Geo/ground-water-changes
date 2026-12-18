package ua.geodesy.gracegw.hydro;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import ua.geodesy.gracegw.io.ShapefileReader;
import ua.geodesy.gracegw.sh.GeographicGrid;

/**
 * Регіони дослідження на сітці: Україна в межах, визнаних міжнародним правом (Natural Earth 1:10m,
 * ne_10m_admin_0_countries_ukr),
 * басейни {@link Basin} повністю і їхні українські частини (басейн ∩ Україна).
 */
public final class StudyRegions {

    /** Атрибут і значення коду країни в Natural Earth admin-0. */
    static final String NE_COUNTRY_CODE = "ADM0_A3";
    static final String NE_UKRAINE = "UKR";

    /** Ключ маски України і суфікс української частини басейну. */
    public static final String UKRAINE = "ukraine";
    public static final String UA_PART_SUFFIX = "_ua";

    private StudyRegions() {
    }

    /** Полігони України з файлу Natural Earth admin-0. */
    public static List<Polygon> ukraine(Path naturalEarthShp) throws IOException {
        List<Polygon> out = new ArrayList<>();
        for (ShapefileReader.ShapeRecord r : ShapefileReader.read(naturalEarthShp)) {
            if (NE_UKRAINE.equals(r.attributes().get(NE_COUNTRY_CODE)) && !r.parts().isEmpty()) {
                out.add(Polygon.of(r.parts()));
            }
        }
        if (out.isEmpty()) {
            throw new IOException("У файлі немає запису " + NE_COUNTRY_CODE + " = " + NE_UKRAINE + ": " + naturalEarthShp);
        }
        return out;
    }

    /**
     * Маски на сітці: {@code ukraine}, для кожного басейну — {@code код} (увесь басейн) і
     * {@code код_ua} (українська частина), у порядку {@link Basin}.
     */
    public static Map<String, RegionMask> masks(GeographicGrid grid, Path naturalEarthShp, Path hydroBasinsShp,
            int subdivisions) throws IOException {
        List<Polygon> ua = ukraine(naturalEarthShp);
        Basins basins = Basins.read(hydroBasinsShp);
        Map<String, RegionMask> out = new LinkedHashMap<>();
        out.put(UKRAINE, RegionMask.of(grid, subdivisions, ua));
        for (Basin b : Basin.values()) {
            List<Polygon> poly = basins.polygons(basins.upstream(b.outlet()));
            out.put(b.code(), RegionMask.of(grid, subdivisions, poly));
            out.put(b.code() + UA_PART_SUFFIX, RegionMask.of(grid, subdivisions, poly, ua));
        }
        return Collections.unmodifiableMap(out);
    }
}
