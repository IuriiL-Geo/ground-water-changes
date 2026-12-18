package ua.geodesy.gracegw.hydro;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.hipparchus.stat.regression.OLSMultipleLinearRegression;

/**
 * Питома водовіддача S_y — перехід від зміни запасів підземних вод (мм шару води) до зміни рівня
 * безнапірного горизонту: ΔH = ΔGWS / S_y (план дослідження, розд. 2). Три варіанти:
 * <ol>
 *   <li>діапазон з літератури за типом відкладів (Johnson, 1967);</li>
 *   <li>пористість GLHYMPS 2.0 у точці свердловини як верхня межа S_y (Huscroft et al., 2018) —
 *       значення бере інтеграційна перевірка з полігонів GLHYMPS;</li>
 *   <li>оцінка з даних: регресія GWSA на рівень свердловин ({@link #fit}) або відношення річних амплітуд
 *       ({@link #fitAnnualAmplitude}).</li>
 * </ol>
 */
public final class SpecificYield {

    /**
     * Питома водовіддача відкладів за підсумковою таблицею Johnson (1967), USGS Water-Supply Paper 1662-D,
     * с. D1 (округлено до цілих відсотків): максимум, мінімум і середнє, %.
     */
    public enum Material {
        CLAY(5, 0, 2),
        SILT(19, 3, 8),
        SANDY_CLAY(12, 3, 7),
        FINE_SAND(28, 10, 21),
        MEDIUM_SAND(32, 15, 26),
        COARSE_SAND(35, 20, 27),
        GRAVELLY_SAND(35, 20, 25),
        FINE_GRAVEL(35, 21, 25),
        MEDIUM_GRAVEL(26, 13, 23),
        COARSE_GRAVEL(26, 12, 22);

        private final double maximum;
        private final double minimum;
        private final double average;

        Material(int maxPercent, int minPercent, int averagePercent) {
            this.maximum = maxPercent / HydroConstants.PERCENT;
            this.minimum = minPercent / HydroConstants.PERCENT;
            this.average = averagePercent / HydroConstants.PERCENT;
        }

        public double maximum() {
            return maximum;
        }

        public double minimum() {
            return minimum;
        }

        public double average() {
            return average;
        }
    }

    /** Діапазон S_y: найменше і найбільше значення та центральне (середнє середніх відкладів класу). */
    public record Range(double minimum, double maximum, double central) {
    }

    /**
     * Відповідність класів літології IHME1500 рівня 3 (стовпець ihme_level3 статичних атрибутів EUGM)
     * відкладам таблиці Johnson (1967). Для вапняків, мергелів і щільних пісковиків таблиця значень не
     * дає — для них лишається лише варіант GLHYMPS.
     */
    private static final Map<String, Set<Material>> LITHOLOGY = Map.of(
            "Sands", EnumSet.of(Material.FINE_SAND, Material.MEDIUM_SAND, Material.COARSE_SAND),
            "Sandstones and sands", EnumSet.of(Material.FINE_SAND, Material.MEDIUM_SAND, Material.COARSE_SAND),
            "Gravels", EnumSet.of(Material.FINE_GRAVEL, Material.MEDIUM_GRAVEL, Material.COARSE_GRAVEL),
            "Silts", EnumSet.of(Material.SILT),
            "Clays", EnumSet.of(Material.CLAY));

    private SpecificYield() {
    }

    /** Діапазон S_y для класу літології IHME1500 рівня 3; порожньо, якщо в таблиці Johnson відповідника немає. */
    public static Optional<Range> literature(String ihmeLevel3) {
        Set<Material> set = LITHOLOGY.get(ihmeLevel3 == null ? "" : ihmeLevel3.strip());
        if (set == null) {
            return Optional.empty();
        }
        double min = set.stream().mapToDouble(Material::minimum).min().orElseThrow();
        double max = set.stream().mapToDouble(Material::maximum).max().orElseThrow();
        double central = set.stream().mapToDouble(Material::average).average().orElseThrow();
        return Optional.of(new Range(min, max, central));
    }

    /** Рівень, м, що відповідає зміні запасів, мм: ΔH = ΔGWS / (1000·S_y). */
    public static double[] toHead(double[] gwsaMm, double sy) {
        double[] h = new double[gwsaMm.length];
        for (int k = 0; k < h.length; k++) {
            h[k] = gwsaMm[k] / (HydroConstants.M_TO_MM * sy);
        }
        return h;
    }

    /**
     * Оцінка S_y регресією GWSA (мм) на ΔH (м) після вилучення середніх: S_y = Σ g′h′ / (1000·Σ h′²).
     * Пари з NaN пропускаються.
     */
    public static double fit(double[] gwsaMm, double[] headM) {
        double sg = 0;
        double sh = 0;
        int n = 0;
        for (int k = 0; k < gwsaMm.length; k++) {
            if (!Double.isNaN(gwsaMm[k]) && !Double.isNaN(headM[k])) {
                sg += gwsaMm[k];
                sh += headM[k];
                n++;
            }
        }
        double mg = sg / n;
        double mh = sh / n;
        double num = 0;
        double den = 0;
        for (int k = 0; k < gwsaMm.length; k++) {
            if (!Double.isNaN(gwsaMm[k]) && !Double.isNaN(headM[k])) {
                num += (gwsaMm[k] - mg) * (headM[k] - mh);
                den += (headM[k] - mh) * (headM[k] - mh);
            }
        }
        return num / (HydroConstants.M_TO_MM * den);
    }

    /**
     * Оцінка S_y відношенням амплітуд річної гармоніки: S_y = A_GWSA / (1000·A_H). Гармоніку обох рядів
     * оцінено МНК разом зі зсувом і лінійним трендом за місяцями, де є значення.
     */
    public static double fitAnnualAmplitude(List<YearMonth> months, double[] gwsaMm, double[] headM) {
        return annualAmplitude(months, gwsaMm, headM) / (HydroConstants.M_TO_MM * annualAmplitude(months, headM, gwsaMm));
    }

    /** Амплітуда річної гармоніки ряду y за місяцями, де є і y, і other (спільна вибірка). */
    private static double annualAmplitude(List<YearMonth> months, double[] y, double[] other) {
        List<double[]> x = new ArrayList<>();
        List<Double> v = new ArrayList<>();
        for (int k = 0; k < y.length; k++) {
            if (Double.isNaN(y[k]) || Double.isNaN(other[k])) {
                continue;
            }
            double t = ModelStorage.midMonth(months.get(k));
            double w = 2.0 * Math.PI * t;
            x.add(new double[] {t, Math.cos(w), Math.sin(w)});
            v.add(y[k]);
        }
        OLSMultipleLinearRegression ols = new OLSMultipleLinearRegression();
        ols.newSampleData(v.stream().mapToDouble(Double::doubleValue).toArray(), x.toArray(new double[0][]));
        double[] b = ols.estimateRegressionParameters();
        return Math.hypot(b[2], b[3]);
    }
}
