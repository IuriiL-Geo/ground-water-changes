package ua.geodesy.gracegw.hydro;

import static ua.geodesy.gracegw.PhysicalConstants.MILLIMETRES_PER_METRE;
import static ua.geodesy.gracegw.hydro.HydroConstants.ERA5_LAYER_THICKNESS_M;
import static ua.geodesy.gracegw.hydro.HydroConstants.KG_PER_M2_TO_MM;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import ua.geodesy.gracegw.io.GridSeries;
import ua.geodesy.gracegw.io.NetcdfGridReader;
import ua.geodesy.gracegw.sh.GeographicGrid;

/**
 * Моделі суші для віднімання ґрунтової вологи (SM), снігу (SWE) і води на рослинах (CWS) від TWSA GRACE.
 * Усі складники — шар води в мм.
 * <ul>
 *   <li>GLDAS-2.1 Noah, 1°, щомісяця (Rodell et al., 2004; Rui, Beaudoing, 2025, README GLDAS-2, розд. 3.3, 3.5): чотири шари
 *       0–10, 10–40, 40–100, 100–200 см, кг/м²; TWS = SM + SWE + CWS.</li>
 *   <li>GLDAS-2.1 CLSM (Catchment): шарів немає; профільна волога містить неглибокі ґрунтові води, тож SM —
 *       волога кореневої зони 0–100 см (SoilMoist_RZ_inst), а TWS — змінна моделі TWS_inst, що включає
 *       ґрунтові води: GWS = TWS − RZ − SWE − CanopInt (Rui, Beaudoing, 2025, README GLDAS-2, розд. 3.5, п. 4).</li>
 *   <li>GLDAS-2.1 VIC: три шари (у файлах 2.1 — 0–30 см і два глибші змінної товщини; README наводить
 *       0–10 см), кг/м²; TWS = SM + SWE + CWS.</li>
 *   <li>ERA5-Land, місячні середні (Muñoz-Sabater et al., 2021): об'ємна волога 4 шарів × товщина шару,
 *       водний еквівалент снігу (sd) і вода на поверхні рослин і ґрунту (src, skin reservoir), м в. е.</li>
 * </ul>
 * Окремо — волога товщі 0–1 м (SM_TOP) для порівняння з кореневою зоною ESA CCI SM (Pasik et al., 2023):
 * Noah — шари 0–10, 10–40, 40–100 см; CLSM — коренева зона 0–100 см; ERA5-Land — шари 0–7, 7–28, 28–100 см.
 * У VIC шар 2 має змінну товщину, межі 1 м немає — SM_TOP = NaN.
 */
public enum LandModel {
    NOAH("GLDAS_NOAH10_M.A*.nc4",
            List.of(kg("SoilMoi0_10cm_inst"), kg("SoilMoi10_40cm_inst"), kg("SoilMoi40_100cm_inst"),
                    kg("SoilMoi100_200cm_inst")),
            kg("SWE_inst"), kg("CanopInt_inst"), null, 3),
    CLSM("GLDAS_CLSM10_M.A*.nc4", List.of(kg("SoilMoist_RZ_inst")), kg("SWE_inst"), kg("CanopInt_inst"),
            kg("TWS_inst"), 1),
    VIC("GLDAS_VIC10_M.A*.nc4",
            List.of(kg("SoilMoi0_30cm_inst"), kg("SoilMoi_depth2_inst"), kg("SoilMoi_depth3_inst")),
            kg("SWE_inst"), kg("CanopInt_inst"), null, 0),
    ERA5LAND("era5land_monthly_[0-9][0-9][0-9][0-9]{.nc,_*.nc}",
            List.of(layer("swvl1", 0), layer("swvl2", 1), layer("swvl3", 2), layer("swvl4", 3)),
            new Term("sd", MILLIMETRES_PER_METRE), new Term("src", MILLIMETRES_PER_METRE), null, 3);

    /** Змінна файлу і множник переведення в мм шару води. */
    public record Term(String variable, double factor) {
    }

    /**
     * Складники запасів на сітці, мм; NaN — немає даних (океан, внутрішні водойми). {@code smTop} —
     * волога товщі 0–1 м (NaN, якщо модель такої межі не має).
     */
    public record Components(double[][] sm, double[][] swe, double[][] cws, double[][] tws, double[][] smTop) {

        /** Складники без вологи 0–1 м (поле {@code smTop} заповнюється NaN). */
        public Components(double[][] sm, double[][] swe, double[][] cws, double[][] tws) {
            this(sm, swe, cws, tws, nanLike(sm));
        }

        private static double[][] nanLike(double[][] f) {
            double[][] out = new double[f.length][];
            for (int i = 0; i < f.length; i++) {
                out[i] = new double[f[i].length];
                java.util.Arrays.fill(out[i], Double.NaN);
            }
            return out;
        }
    }

    /** Один місяць моделі: сітка і складники. */
    public record Month(YearMonth month, GeographicGrid grid, Components components) {
    }

    private static Term kg(String v) {
        return new Term(v, KG_PER_M2_TO_MM);
    }

    private static Term layer(String v, int k) {
        return new Term(v, ERA5_LAYER_THICKNESS_M[k] * MILLIMETRES_PER_METRE);
    }

    private final String fileGlob;
    private final List<Term> soil;
    private final Term snow;
    private final Term canopy;
    private final Term total;
    /** Кількість перших шарів {@code soil}, що разом дають товщу 0–1 м (0 — межі 1 м немає). */
    private final int topLayers;

    LandModel(String fileGlob, List<Term> soil, Term snow, Term canopy, Term total, int topLayers) {
        this.fileGlob = fileGlob;
        this.soil = soil;
        this.snow = snow;
        this.canopy = canopy;
        this.total = total;
        this.topLayers = topLayers;
    }

    /** Чи має модель вологу товщі 0–1 м (SM_TOP). */
    public boolean hasTopMetre() {
        return topLayers > 0;
    }

    /** Чи глобальне поле моделі (GLDAS) — потрібне для коефіцієнтів підсилення. */
    public boolean isGlobal() {
        return this != ERA5LAND;
    }

    /** Змінні файлів у порядку: шари ґрунту, сніг, вода на рослинах, TWS моделі (якщо є). */
    public List<String> variables() {
        List<String> v = new ArrayList<>();
        soil.forEach(t -> v.add(t.variable()));
        v.add(snow.variable());
        v.add(canopy.variable());
        if (total != null) {
            v.add(total.variable());
        }
        return List.copyOf(v);
    }

    /**
     * Складники з полів змінних (одиниці файлу); NaN у будь-якій змінній дає NaN у сумі.
     *
     * @throws IllegalArgumentException якщо бракує змінної
     */
    public Components combine(Map<String, double[][]> fields) {
        for (String v : variables()) {
            if (!fields.containsKey(v)) {
                throw new IllegalArgumentException("Немає змінної " + v + " моделі " + this);
            }
        }
        double[][] first = fields.get(snow.variable());
        int nlat = first.length;
        int nlon = first[0].length;
        double[][] sm = new double[nlat][nlon];
        double[][] swe = new double[nlat][nlon];
        double[][] cws = new double[nlat][nlon];
        double[][] tws = new double[nlat][nlon];
        double[][] top = new double[nlat][nlon];
        for (int i = 0; i < nlat; i++) {
            for (int j = 0; j < nlon; j++) {
                double s = 0;
                double st = hasTopMetre() ? 0 : Double.NaN;
                for (int l = 0; l < soil.size(); l++) {
                    Term t = soil.get(l);
                    double v = t.factor() * fields.get(t.variable())[i][j];
                    s += v;
                    if (l < topLayers) {
                        st += v;
                    }
                }
                sm[i][j] = s;
                top[i][j] = st;
                swe[i][j] = snow.factor() * fields.get(snow.variable())[i][j];
                cws[i][j] = canopy.factor() * fields.get(canopy.variable())[i][j];
                tws[i][j] = total != null ? total.factor() * fields.get(total.variable())[i][j]
                        : sm[i][j] + swe[i][j] + cws[i][j];
            }
        }
        return new Components(sm, swe, cws, tws, top);
    }

    /** Файли моделі в каталозі, відсортовані за іменем (тобто за часом). */
    public List<Path> files(Path dir) throws IOException {
        List<Path> out = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, fileGlob)) {
            ds.forEach(out::add);
        }
        out.sort(null);
        return out;
    }

    /**
     * Місяці одного файлу (GLDAS — один, ERA5-Land — до 12). Місяць — за моментом часу файлу
     * (GLDAS — середина інтервалу за time_bnds, ERA5-Land — початок місяця).
     */
    public List<Month> read(Path file, NetcdfGridReader.Region region) throws IOException {
        Map<String, GridSeries> vars = new LinkedHashMap<>();
        for (String v : variables()) {
            vars.put(v, NetcdfGridReader.read(file, v, region));
        }
        GridSeries ref = vars.get(snow.variable());
        if (!ref.hasTime()) {
            throw new IOException("Немає осі часу: " + file);
        }
        List<Month> out = new ArrayList<>(ref.size());
        for (int k = 0; k < ref.size(); k++) {
            Map<String, double[][]> f = new LinkedHashMap<>();
            for (Map.Entry<String, GridSeries> e : vars.entrySet()) {
                if (e.getValue().size() != ref.size()) {
                    throw new IOException("Різна кількість моментів у змінних файлу " + file);
                }
                f.put(e.getKey(), e.getValue().values()[k]);
            }
            out.add(new Month(YearMonth.from(ref.time()[k]), ref.grid(), combine(f)));
        }
        return out;
    }
}
