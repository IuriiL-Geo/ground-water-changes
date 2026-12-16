package ua.geodesy.gracegw.sh;

import static ua.geodesy.gracegw.sh.ShConstants.FULL_CIRCLE_DEG;
import static ua.geodesy.gracegw.sh.ShConstants.GRID_STEP_TOLERANCE;
import static ua.geodesy.gracegw.sh.ShConstants.NORTH_POLE_DEG;

/**
 * Географічна сітка: широти φᵢ (рядки) і довготи λⱼ (стовпці). Значення на сітці всюди подаються
 * як {@code double[nlat][nlon]}; широти зростають з півдня на північ, довготи — на схід.
 *
 * <p>Два види сіток:
 * <ul>
 *   <li>{@link #regular} — регулярна сітка з реєстрацією за клітинками: вузли в центрах клітинок
 *       (як у GLDAS і масконах JPL), відомі межі клітинок;</li>
 *   <li>{@link #gaussLegendre} — сітка для точного аналізу до степеня N: N+1 широт у вузлах
 *       Гауса–Лежандра (cos θᵢ = tᵢ) і 2N+2 рівновіддалених довгот від 0°.</li>
 * </ul>
 *
 * <p>Кути на вході й виході — у градусах; для обчислень сітка також дає cos θ і sin θ
 * кошироти θ = π/2 − φ. Об'єкт незмінний.
 */
public final class GeographicGrid {

    private final double[] latDeg;
    private final double[] lonDeg;
    private final double[] lonRad;
    private final double[] cosTheta;
    private final double[] sinTheta;
    /** Межі клітинок регулярної сітки (nlat+1 і nlon+1 значень), градуси; null для сітки Гауса–Лежандра. */
    private final double[] latBounds;
    private final double[] lonBounds;
    /** Ваги квадратури Гауса–Лежандра за t = cos θ; null для регулярної сітки. */
    private final double[] gaussWeights;
    private final int gaussDegree;

    private GeographicGrid(double[] latDeg, double[] lonDeg, double[] cosTheta, double[] sinTheta,
            double[] latBounds, double[] lonBounds, double[] gaussWeights, int gaussDegree) {
        this.latDeg = latDeg;
        this.lonDeg = lonDeg;
        this.cosTheta = cosTheta;
        this.sinTheta = sinTheta;
        this.latBounds = latBounds;
        this.lonBounds = lonBounds;
        this.gaussWeights = gaussWeights;
        this.gaussDegree = gaussDegree;
        lonRad = new double[lonDeg.length];
        for (int j = 0; j < lonDeg.length; j++) {
            lonRad[j] = Math.toRadians(lonDeg[j]);
        }
    }

    /**
     * Регулярна сітка з вузлами в центрах клітинок розміром step × step.
     *
     * @param latSouth південна межа, градуси (≥ −90)
     * @param latNorth північна межа, градуси (≤ 90, &gt; latSouth)
     * @param lonWest західна межа, градуси
     * @param lonEast східна межа, градуси (&gt; lonWest, lonEast − lonWest ≤ 360)
     * @param step крок, градуси; межі мають бути кратні кроку
     */
    public static GeographicGrid regular(double latSouth, double latNorth, double lonWest, double lonEast,
            double step) {
        if (!(step > 0.0) || !Double.isFinite(step)) {
            throw new IllegalArgumentException("Крок має бути додатним: " + step);
        }
        if (!(latSouth >= -NORTH_POLE_DEG && latNorth <= NORTH_POLE_DEG && latSouth < latNorth)) {
            throw new IllegalArgumentException(
                    "Потрібно −90 ≤ latSouth < latNorth ≤ 90: " + latSouth + ", " + latNorth);
        }
        if (!(lonWest < lonEast && lonEast - lonWest <= FULL_CIRCLE_DEG)) {
            throw new IllegalArgumentException(
                    "Потрібно lonWest < lonEast, lonEast − lonWest ≤ 360: " + lonWest + ", " + lonEast);
        }
        int nlat = cellCount(latNorth - latSouth, step, "широтою");
        int nlon = cellCount(lonEast - lonWest, step, "довготою");

        double[] latB = new double[nlat + 1];
        double[] lat = new double[nlat];
        double[] cosT = new double[nlat];
        double[] sinT = new double[nlat];
        for (int i = 0; i <= nlat; i++) {
            latB[i] = latSouth + i * step;
        }
        for (int i = 0; i < nlat; i++) {
            lat[i] = latSouth + (i + 0.5) * step;
            double phi = Math.toRadians(lat[i]);
            // θ = π/2 − φ: cos θ = sin φ, sin θ = cos φ.
            cosT[i] = Math.sin(phi);
            sinT[i] = Math.cos(phi);
        }
        double[] lonB = new double[nlon + 1];
        double[] lon = new double[nlon];
        for (int j = 0; j <= nlon; j++) {
            lonB[j] = lonWest + j * step;
        }
        for (int j = 0; j < nlon; j++) {
            lon[j] = lonWest + (j + 0.5) * step;
        }
        return new GeographicGrid(lat, lon, cosT, sinT, latB, lonB, null, -1);
    }

    /**
     * Сітка Гауса–Лежандра для точного аналізу до степеня N: широти — вузли tᵢ квадратури з N+1
     * вузлами (sin φᵢ = cos θᵢ = tᵢ), довготи λⱼ = j·360°/(2N+2), j = 0…2N+1.
     * Вузли мають рівні ваги в λ, тож Σⱼ cos(mλⱼ)cos(kλⱼ) точна для m + k ≤ 2N + 1
     * (Sneeuw, 1994, GJI 118 [рівняння перевірити]).
     *
     * @param maxDegree степінь N ≥ 0
     */
    public static GeographicGrid gaussLegendre(int maxDegree) {
        if (maxDegree < 0) {
            throw new IllegalArgumentException("Степінь має бути ≥ 0: " + maxDegree);
        }
        GaussLegendreQuadrature q = new GaussLegendreQuadrature(maxDegree + 1);
        int nlat = q.size();
        double[] lat = new double[nlat];
        double[] cosT = new double[nlat];
        double[] sinT = new double[nlat];
        for (int i = 0; i < nlat; i++) {
            double t = q.node(i);
            cosT[i] = t;
            // √((1 − t)(1 + t)) точніше за √(1 − t²) біля полюсів.
            sinT[i] = Math.sqrt((1.0 - t) * (1.0 + t));
            lat[i] = Math.toDegrees(Math.atan2(t, sinT[i]));
        }
        int nlon = 2 * maxDegree + 2;
        double[] lon = new double[nlon];
        for (int j = 0; j < nlon; j++) {
            lon[j] = j * FULL_CIRCLE_DEG / nlon;
        }
        return new GeographicGrid(lat, lon, cosT, sinT, null, null, q.weights(), maxDegree);
    }

    private static int cellCount(double span, double step, String axis) {
        double k = span / step;
        long r = Math.round(k);
        if (r < 1 || Math.abs(k - r) > GRID_STEP_TOLERANCE * Math.max(1.0, k)) {
            throw new IllegalArgumentException(
                    "Протяжність за " + axis + " (" + span + "°) не кратна кроку " + step + "°");
        }
        return Math.toIntExact(r);
    }

    /** Кількість широт (рядків). */
    public int nlat() {
        return latDeg.length;
    }

    /** Кількість довгот (стовпців). */
    public int nlon() {
        return lonDeg.length;
    }

    /** Широта i-го рядка, градуси. */
    public double latitude(int i) {
        return latDeg[i];
    }

    /** Довгота j-го стовпця, градуси. */
    public double longitude(int j) {
        return lonDeg[j];
    }

    /** Копія масиву широт, градуси. */
    public double[] latitudes() {
        return latDeg.clone();
    }

    /** Копія масиву довгот, градуси. */
    public double[] longitudes() {
        return lonDeg.clone();
    }

    /** cos θ = sin φ для i-го рядка. */
    public double cosTheta(int i) {
        return cosTheta[i];
    }

    /** sin θ = cos φ ≥ 0 для i-го рядка. */
    public double sinTheta(int i) {
        return sinTheta[i];
    }

    /** Довгота j-го стовпця, радіани. */
    double longitudeRad(int j) {
        return lonRad[j];
    }

    /** Чи це сітка Гауса–Лежандра. */
    public boolean isGaussLegendre() {
        return gaussWeights != null;
    }

    /** Степінь N сітки Гауса–Лежандра. */
    public int gaussDegree() {
        requireGauss();
        return gaussDegree;
    }

    /** Вага квадратури Гауса–Лежандра i-го рядка (за змінною t = cos θ). */
    public double gaussWeight(int i) {
        requireGauss();
        return gaussWeights[i];
    }

    /** Південна межа клітинок i-го рядка, градуси. */
    public double latSouthBound(int i) {
        requireRegular();
        return latBounds[i];
    }

    /** Північна межа клітинок i-го рядка, градуси. */
    public double latNorthBound(int i) {
        requireRegular();
        return latBounds[i + 1];
    }

    /** Західна межа клітинок j-го стовпця, градуси. */
    public double lonWestBound(int j) {
        requireRegular();
        return lonBounds[j];
    }

    /** Східна межа клітинок j-го стовпця, градуси. */
    public double lonEastBound(int j) {
        requireRegular();
        return lonBounds[j + 1];
    }

    /**
     * Площа клітинки на одиничній сфері, ср: (sin φₙ − sin φₛ)·Δλ.
     * Різниця синусів — через 2·cos((φₙ+φₛ)/2)·sin((φₙ−φₛ)/2), без втрати точності для вузьких смуг.
     */
    public double cellArea(int i, int j) {
        requireRegular();
        double phiS = Math.toRadians(latBounds[i]);
        double phiN = Math.toRadians(latBounds[i + 1]);
        double dLambda = Math.toRadians(lonBounds[j + 1] - lonBounds[j]);
        return 2.0 * Math.cos(0.5 * (phiN + phiS)) * Math.sin(0.5 * (phiN - phiS)) * dLambda;
    }

    /** Перевіряє, що масив значень має розмір nlat × nlon і не містить NaN чи нескінченностей. */
    void checkValues(double[][] values) {
        if (values.length != nlat()) {
            throw new IllegalArgumentException("Рядків має бути " + nlat() + ", а не " + values.length);
        }
        for (int i = 0; i < values.length; i++) {
            if (values[i].length != nlon()) {
                throw new IllegalArgumentException(
                        "Рядок " + i + ": стовпців має бути " + nlon() + ", а не " + values[i].length);
            }
            for (int j = 0; j < values[i].length; j++) {
                if (!Double.isFinite(values[i][j])) {
                    throw new IllegalArgumentException("Нескінченне значення або NaN у вузлі (" + i + ", " + j
                            + "); пропуски має заповнити викликач (наприклад, океан = 0)");
                }
            }
        }
    }

    private void requireGauss() {
        if (gaussWeights == null) {
            throw new IllegalStateException("Це не сітка Гауса–Лежандра");
        }
    }

    private void requireRegular() {
        if (latBounds == null) {
            throw new IllegalStateException("Сітка Гауса–Лежандра не має меж клітинок");
        }
    }
}
