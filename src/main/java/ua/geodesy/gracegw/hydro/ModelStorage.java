package ua.geodesy.gracegw.hydro;

import java.io.IOException;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import ua.geodesy.gracegw.corr.ReferencePeriod;
import ua.geodesy.gracegw.io.DecimalYear;
import ua.geodesy.gracegw.io.NetcdfGridReader;
import ua.geodesy.gracegw.sh.GeographicGrid;

/**
 * Місячні регіональні ряди запасів води моделі суші: середні SM, SWE, CWS і TWS по масках регіонів
 * ({@link RegionMask#mean}, клітинки без даних пропускаються), мм. Поля після осереднення не зберігаються.
 * Момент місяця — середина календарного місяця в десяткових роках (як середина інтервалу осереднення GSM).
 */
public final class ModelStorage {

    /** Складник запасів; SM_TOP — волога товщі 0–1 м (NaN для моделей без такої межі). */
    public enum Component { SM, SWE, CWS, TWS, SM_TOP }

    private final LandModel model;
    private final List<YearMonth> months;
    private final double[] years;
    private final Map<String, Map<Component, double[]>> series;

    private ModelStorage(LandModel model, List<YearMonth> months, double[] years,
            Map<String, Map<Component, double[]>> series) {
        this.model = model;
        this.months = months;
        this.years = years;
        this.series = series;
    }

    /** Середина календарного місяця, десятковий рік. */
    public static double midMonth(YearMonth ym) {
        return DecimalYear.of(DecimalYear.midpoint(ym.atDay(1).atStartOfDay(), ym.plusMonths(1).atDay(1).atStartOfDay()));
    }

    public static Builder builder(LandModel model, Map<String, RegionMask> masks) {
        return new Builder(model, masks);
    }

    /** Накопичує середні по масках місяць за місяцем. */
    public static final class Builder {
        private final LandModel model;
        private final Map<String, RegionMask> masks;
        private final TreeMap<YearMonth, Map<String, double[]>> rows = new TreeMap<>();

        private Builder(LandModel model, Map<String, RegionMask> masks) {
            if (masks.isEmpty()) {
                throw new IllegalArgumentException("Потрібна хоча б одна маска");
            }
            this.model = model;
            this.masks = new LinkedHashMap<>(masks);
        }

        /** Додає місяць; поля — на сітці масок. */
        public Builder add(YearMonth month, LandModel.Components c) {
            if (rows.containsKey(month)) {
                throw new IllegalArgumentException("Місяць " + month + " уже є");
            }
            Map<String, double[]> r = new LinkedHashMap<>();
            masks.forEach((name, m) -> r.put(name,
                    new double[] {m.mean(c.sm()), m.mean(c.swe()), m.mean(c.cws()), m.mean(c.tws()), m.mean(c.smTop())}));
            rows.put(month, r);
            return this;
        }

        /** Чи є вже такий місяць. */
        public boolean contains(YearMonth month) {
            return rows.containsKey(month);
        }

        public ModelStorage build() {
            List<YearMonth> ms = new ArrayList<>(rows.keySet());
            double[] t = new double[ms.size()];
            for (int k = 0; k < t.length; k++) {
                t[k] = midMonth(ms.get(k));
            }
            Map<String, Map<Component, double[]>> s = new LinkedHashMap<>();
            for (String name : masks.keySet()) {
                Map<Component, double[]> byC = new EnumMap<>(Component.class);
                for (Component c : Component.values()) {
                    double[] x = new double[ms.size()];
                    for (int k = 0; k < x.length; k++) {
                        x[k] = rows.get(ms.get(k)).get(name)[c.ordinal()];
                    }
                    byC.put(c, x);
                }
                s.put(name, byC);
            }
            return new ModelStorage(model, Collections.unmodifiableList(ms), t, s);
        }
    }

    /**
     * Читає всі файли моделі з каталогу й осереднює по масках. Маски будуються один раз на сітці першого
     * файлу (у межах {@code region}); сітки решти файлів мають бути такими самими. Місяць, що вже прочитано
     * з попереднього файлу (річний файл ERA5-Land і пробний запит одного місяця того самого року),
     * пропускається: файли йдуть за іменем, тож береться річний.
     */
    public static ModelStorage read(LandModel model, Path dir, NetcdfGridReader.Region region,
            Function<GeographicGrid, Map<String, RegionMask>> maskFactory) throws IOException {
        List<Path> files = model.files(dir);
        if (files.isEmpty()) {
            throw new IOException("Немає файлів моделі " + model + " у " + dir);
        }
        Builder b = null;
        GeographicGrid grid = null;
        for (Path f : files) {
            for (LandModel.Month m : model.read(f, region)) {
                if (b == null) {
                    grid = m.grid();
                    b = builder(model, maskFactory.apply(grid));
                } else if (m.grid().nlat() != grid.nlat() || m.grid().nlon() != grid.nlon()
                        || m.grid().latitude(0) != grid.latitude(0) || m.grid().longitude(0) != grid.longitude(0)) {
                    throw new IOException("Сітка файлу відрізняється від першого: " + f);
                }
                if (!b.contains(m.month())) {
                    b.add(m.month(), m.components());
                }
            }
        }
        return b.build();
    }

    public LandModel model() {
        return model;
    }

    public List<YearMonth> months() {
        return months;
    }

    /** Середини місяців, десяткові роки (копія). */
    public double[] decimalYears() {
        return years.clone();
    }

    /** Назви регіонів у порядку масок. */
    public List<String> regions() {
        return List.copyOf(series.keySet());
    }

    /** Ряд складника для регіону (копія). */
    public double[] series(String region, Component c) {
        Map<Component, double[]> r = series.get(region);
        if (r == null) {
            throw new IllegalArgumentException("Немає регіону " + region);
        }
        return r.get(c).clone();
    }

    /**
     * Аномалії: від кожного ряду віднято його середнє за місяці опорного періоду (NaN пропускаються).
     *
     * @throws IllegalStateException якщо в опорному періоді немає жодного місяця
     */
    public ModelStorage anomalies(ReferencePeriod ref) {
        boolean any = false;
        for (double t : years) {
            any |= ref.contains(t);
        }
        if (!any) {
            throw new IllegalStateException("Немає місяців в опорному періоді " + ref);
        }
        Map<String, Map<Component, double[]>> s = new LinkedHashMap<>();
        series.forEach((name, byC) -> {
            Map<Component, double[]> out = new EnumMap<>(Component.class);
            byC.forEach((c, x) -> out.put(c, minusReferenceMean(x, years, ref)));
            s.put(name, out);
        });
        return new ModelStorage(model, months, years, s);
    }

    /** Ряд мінус його середнє за опорний період (без NaN). */
    static double[] minusReferenceMean(double[] x, double[] t, ReferencePeriod ref) {
        double sum = 0;
        int n = 0;
        for (int k = 0; k < x.length; k++) {
            if (ref.contains(t[k]) && !Double.isNaN(x[k])) {
                sum += x[k];
                n++;
            }
        }
        double mean = n > 0 ? sum / n : Double.NaN;
        double[] y = new double[x.length];
        for (int k = 0; k < x.length; k++) {
            y[k] = x[k] - mean;
        }
        return y;
    }

    /** Ряд на заданих місяцях (NaN, якщо місяця в моделі немає). */
    public double[] aligned(String region, Component c, List<YearMonth> want) {
        double[] x = series(region, c);
        Map<YearMonth, Integer> idx = new HashMap<>();
        for (int k = 0; k < months.size(); k++) {
            idx.put(months.get(k), k);
        }
        double[] out = new double[want.size()];
        for (int k = 0; k < out.length; k++) {
            Integer i = idx.get(want.get(k));
            out[k] = i == null ? Double.NaN : x[i];
        }
        return out;
    }
}
