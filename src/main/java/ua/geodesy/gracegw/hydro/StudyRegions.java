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
 * басейни {@link Basin} повністю і їхні українські частини (басейн ∩ Україна), а за наявності файлу
 * Natural Earth admin-1 — групи областей {@link HydroConstants#OBLAST_GROUPS} (група ∩ Україна).
 */
public final class StudyRegions {

    /** Атрибут і значення коду країни в Natural Earth admin-0. */
    static final String NE_COUNTRY_CODE = "ADM0_A3";
    static final String NE_UKRAINE = "UKR";

    /**
     * Атрибути Natural Earth admin-1: код області ISO 3166-2 і код країни. Області вибирають лише за кодом
     * ISO 3166-2: атрибут країни для UA-43 і UA-40 (тимчасово окуповані Російською Федерацією АР Крим і
     * м. Севастополь) у Natural Earth не відповідає міжнародно-правовому статусу цих територій і кордону,
     * визнаному міжнародним правом, тому не використовується.
     */
    static final String NE_ISO_3166_2 = "iso_3166_2";
    static final String NE_COUNTRY_CODE_ADMIN1 = "adm0_a3";

    /** Ключі масок груп областей (Г3). */
    public static final String CENTRAL = "central";
    public static final String SOUTH = "south";
    public static final String SOUTH_CRIMEA = "south_crimea";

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
        return masks(grid, naturalEarthShp, hydroBasinsShp, null, subdivisions);
    }

    /**
     * Те саме і, якщо {@code admin1Shp} не null, маски груп областей {@link HydroConstants#OBLAST_GROUPS}
     * (об'єднання областей ∩ Україна) у кінці переліку.
     */
    public static Map<String, RegionMask> masks(GeographicGrid grid, Path naturalEarthShp, Path hydroBasinsShp,
            Path admin1Shp, int subdivisions) throws IOException {
        List<Polygon> ua = ukraine(naturalEarthShp);
        Basins basins = Basins.read(hydroBasinsShp);
        Map<String, RegionMask> out = new LinkedHashMap<>();
        out.put(UKRAINE, RegionMask.of(grid, subdivisions, ua));
        for (Basin b : Basin.values()) {
            List<Polygon> poly = basins.polygons(basins.upstream(b.outlet()));
            out.put(b.code(), RegionMask.of(grid, subdivisions, poly));
            out.put(b.code() + UA_PART_SUFFIX, RegionMask.of(grid, subdivisions, poly, ua));
        }
        if (admin1Shp != null) {
            List<ShapefileReader.ShapeRecord> admin1 = ShapefileReader.read(admin1Shp);
            for (Map.Entry<String, List<String>> g : HydroConstants.OBLAST_GROUPS.entrySet()) {
                out.put(g.getKey(), RegionMask.of(grid, subdivisions, select(admin1, g.getValue()), ua));
            }
        }
        return Collections.unmodifiableMap(out);
    }

    /**
     * Полігони записів admin-1 із заданими кодами ISO 3166-2, у порядку записів файлу.
     *
     * @throws IllegalArgumentException якщо якогось коду у файлі немає
     */
    static List<Polygon> select(List<ShapefileReader.ShapeRecord> records, List<String> isoCodes) {
        List<Polygon> out = new ArrayList<>();
        java.util.Set<String> found = new java.util.HashSet<>();
        for (ShapefileReader.ShapeRecord r : records) {
            Object code = r.attributes().get(NE_ISO_3166_2);
            if (code != null && isoCodes.contains(code.toString().trim()) && !r.parts().isEmpty()) {
                out.add(Polygon.of(r.parts()));
                found.add(code.toString().trim());
            }
        }
        for (String c : isoCodes) {
            if (!found.contains(c)) {
                throw new IllegalArgumentException("У файлі admin-1 немає області " + NE_ISO_3166_2 + " = " + c);
            }
        }
        return out;
    }

    /**
     * Коди ISO 3166-2 областей Natural Earth admin-1, що містять точки (наприклад {@code UA-43}). Атрибут
     * країни admin-1 не використовується (див. {@link #NE_ISO_3166_2}): АР Крим і м. Севастополь — тимчасово
     * окуповані Російською Федерацією території України — мають коди UA-43 і UA-40. Точка поза всіма
     * областями (у морі, на острові без полігона) — null.
     *
     * @param points точки {довгота, широта}, градуси
     */
    static List<String> isoCodes(List<ShapefileReader.ShapeRecord> records, double[][] points) {
        List<Polygon> poly = new ArrayList<>();
        List<String> code = new ArrayList<>();
        for (ShapefileReader.ShapeRecord r : records) {
            Object iso = r.attributes().get(NE_ISO_3166_2);
            if (iso != null && !r.parts().isEmpty()) {
                poly.add(Polygon.of(r.parts()));
                code.add(iso.toString().trim());
            }
        }
        List<String> out = new ArrayList<>();
        for (double[] p : points) {
            String c = null;
            for (int k = 0; k < poly.size() && c == null; k++) {
                if (poly.get(k).contains(p[0], p[1])) {
                    c = code.get(k);
                }
            }
            out.add(c);
        }
        return out;
    }

    /** Те саме з файлу admin-1 (читаються лише записи, рамки яких містять точки). */
    public static List<String> isoCodes(Path admin1Shp, double[][] points) throws IOException {
        List<List<ShapefileReader.ShapeRecord>> containing = ShapefileReader.readContaining(admin1Shp, points);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < points.length; i++) {
            out.add(isoCodes(containing.get(i), new double[][] {points[i]}).get(0));
        }
        return out;
    }

    /** Коди країн (ISO 3166-1 alpha-2) точок: префікс коду ISO 3166-2 ({@link #isoCodes}); поза областями — null. */
    static List<String> countryCodes(List<ShapefileReader.ShapeRecord> records, double[][] points) {
        return isoCodes(records, points).stream().map(StudyRegions::country).toList();
    }

    /** Код країни з коду ISO 3166-2 (частина до дефіса); null — null. */
    public static String country(String iso3166_2) {
        if (iso3166_2 == null) {
            return null;
        }
        String s = iso3166_2.trim();
        int dash = s.indexOf('-');
        return dash > 0 ? s.substring(0, dash) : s;
    }
}
