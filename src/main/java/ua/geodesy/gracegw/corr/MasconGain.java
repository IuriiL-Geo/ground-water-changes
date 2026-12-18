package ua.geodesy.gracegw.corr;

import ua.geodesy.gracegw.io.GridSeries;

/**
 * Коефіцієнти підсилення (gain, scale factors), що відновлюють амплітуду сигналу, втрачену через обмежену
 * роздільність і згладжування (Landerer &amp; Swenson, 2012, Water Resour. Res. 48, W04531).
 *
 * <p>Маскони JPL RL06.3Mv04 CRI мають коефіцієнти в змінній {@code scale_factor}. На південному
 * узбережжі України 15 клітинок суходолу мають від'ємні коефіцієнти (до −0,19), тож для порівнянь
 * передбачено кілька правил ({@link GainPolicy}), вплив яких оцінює {@code CorrIT}. Власні коефіцієнти
 * для гармонічного шляху оцінює {@link #estimate} за моделлю (GLDAS) після модуля {@code filter}.
 */
public final class MasconGain {

    /** Правило застосування коефіцієнтів до поля масконів. */
    public enum GainPolicy {
        /** Не застосовувати. */
        NONE,
        /** Застосувати в усіх клітинках зі скінченним коефіцієнтом. */
        AS_GIVEN,
        /** Лише в клітинках суходолу (маска = 1). */
        LAND_ONLY,
        /** Лише на суходолі й лише невід'ємні; клітинки з від'ємним коефіцієнтом лишаються без змін. */
        LAND_NONNEGATIVE
    }

    /**
     * @param series ряд після застосування
     * @param changedCells кількість клітинок, до яких застосовано коефіцієнт
     * @param negativeCells кількість клітинок суходолу з від'ємним коефіцієнтом
     */
    public record Result(GridSeries series, int changedCells, int negativeCells) {
    }

    private MasconGain() {
    }

    /**
     * @param ewh ряд EWH на сітці масконів
     * @param scale коефіцієнти [широта][довгота] на тій самій сітці (NaN — немає)
     * @param landMask маска суходолу [широта][довгота]: 1 — суходіл
     */
    public static Result apply(GridSeries ewh, double[][] scale, double[][] landMask, GainPolicy policy) {
        int nlat = ewh.grid().nlat();
        int nlon = ewh.grid().nlon();
        check(scale, nlat, nlon, "коефіцієнтів");
        check(landMask, nlat, nlon, "маски");
        double[][] factor = new double[nlat][nlon];
        int changed = 0;
        int negative = 0;
        for (int i = 0; i < nlat; i++) {
            for (int j = 0; j < nlon; j++) {
                double g = scale[i][j];
                boolean land = landMask[i][j] == 1.0;
                if (land && g < 0) {
                    negative++;
                }
                boolean use = switch (policy) {
                    case NONE -> false;
                    case AS_GIVEN -> Double.isFinite(g);
                    case LAND_ONLY -> land && Double.isFinite(g);
                    case LAND_NONNEGATIVE -> land && Double.isFinite(g) && g >= 0;
                };
                factor[i][j] = use ? g : 1.0;
                if (use) {
                    changed++;
                }
            }
        }
        double[][][] v = new double[ewh.size()][nlat][nlon];
        for (int k = 0; k < ewh.size(); k++) {
            for (int i = 0; i < nlat; i++) {
                for (int j = 0; j < nlon; j++) {
                    v[k][i][j] = ewh.values()[k][i][j] * factor[i][j];
                }
            }
        }
        GridSeries out = new GridSeries(ewh.name(), ewh.units(), ewh.longName(), ewh.grid(), ewh.time(),
                ewh.start(), ewh.end(), v);
        return new Result(out, changed, negative);
    }

    /**
     * Коефіцієнт підсилення k, що мінімізує Σ(yᵢ − k·xᵢ)², де y — модельний сигнал без згладжування, x —
     * той самий сигнал після того самого згладжування, що й дані: k = Σxy/Σx² — розв'язок задачі
     * найменших квадратів M = Σ(S_T − k·S_F)² (Landerer &amp; Swenson, 2012, рівн. 1).
     * Сумування — за часом (для клітинки) або за часом і клітинками (для басейну).
     *
     * @return k або NaN, якщо Σx² = 0
     */
    public static double estimate(double[] truth, double[] filtered) {
        if (truth.length != filtered.length) {
            throw new IllegalArgumentException("Різна довжина рядів: " + truth.length + " і " + filtered.length);
        }
        double sxy = 0;
        double sxx = 0;
        for (int i = 0; i < truth.length; i++) {
            sxy += filtered[i] * truth[i];
            sxx += filtered[i] * filtered[i];
        }
        return sxx == 0 ? Double.NaN : sxy / sxx;
    }

    private static void check(double[][] a, int nlat, int nlon, String what) {
        if (a.length != nlat || a[0].length != nlon) {
            throw new IllegalArgumentException("Розмір " + what + " " + a.length + "×" + a[0].length
                    + " не збігається із сіткою " + nlat + "×" + nlon);
        }
    }
}
