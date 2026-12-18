package ua.geodesy.gracegw.io;

/**
 * Картографічні проєкції, потрібні для відкритих наборів даних про підземні води:
 * <ul>
 *   <li>Lambert Azimuthal Equal Area на еліпсоїді (метод EPSG 9820) — координати пунктів EUGM задано в
 *       ETRS89 / LAEA Europe (EPSG:3035); формули — IOGP (2019), Geomatics Guidance Note 7-2,
 *       розд. 3.3.2, с. 78–79;</li>
 *   <li>Cylindrical Equal Area на еліпсоїді, нормальний аспект (метод EPSG 9835) — полігони GLHYMPS 2.0;
 *       GN 7-2 (розд. 3.2.6) відсилає до Snyder (1987), USGS Professional Paper 1395, рівн. 10-13…10-15
 *       і 3-12.</li>
 * </ul>
 * Кути — у радіанах, лінійні величини — у метрах.
 */
public final class Projections {

    /** Еліпсоїд обертання: велика піввісь a, м, і квадрат ексцентриситету e². */
    public record Ellipsoid(double a, double e2) {

        /** Еліпсоїд за великою піввіссю і оберненою сплюснутістю 1/f: e² = f·(2 − f). */
        public static Ellipsoid ofInverseFlattening(double a, double inverseFlattening) {
            double f = 1.0 / inverseFlattening;
            return new Ellipsoid(a, f * (2.0 - f));
        }

        /** Еліпсоїд за великою піввіссю і квадратом ексцентриситету. */
        public static Ellipsoid ofSquaredEccentricity(double a, double e2) {
            return new Ellipsoid(a, e2);
        }

        /** Ексцентриситет e. */
        public double e() {
            return Math.sqrt(e2);
        }

        /**
         * Функція q(φ), пов'язана з автальною широтою (Snyder, 1987, рівн. 3-12; GN 7-2, розд. 3.3.2):
         * q = (1 − e²)·{sin φ / (1 − e² sin² φ) − [1/(2e)]·ln[(1 − e sin φ)/(1 + e sin φ)]}.
         */
        public double q(double lat) {
            double e = e();
            double s = Math.sin(lat);
            return (1.0 - e2) * (s / (1.0 - e2 * s * s) - Math.log((1.0 - e * s) / (1.0 + e * s)) / (2.0 * e));
        }

        /** Радіус автальної сфери (тієї самої площі, що й еліпсоїд): R_q = a·(q_p/2)^½ (GN 7-2, розд. 3.3.2). */
        public double authalicRadius() {
            return a * Math.sqrt(q(Math.PI / 2) / 2.0);
        }
    }

    /** GRS 80 — еліпсоїд ETRS89 (EPSG:3035). */
    public static final Ellipsoid GRS80 = Ellipsoid.ofInverseFlattening(IoConstants.GRS80_A, IoConstants.GRS80_INV_F);

    /** WGS 84 — еліпсоїд проєкції GLHYMPS 2.0. */
    public static final Ellipsoid WGS84 = Ellipsoid.ofInverseFlattening(IoConstants.WGS84_A, IoConstants.WGS84_INV_F);

    private static final double LAT0 = Math.toRadians(IoConstants.ETRS_LAEA_LAT0_DEG);
    private static final double LON0 = Math.toRadians(IoConstants.ETRS_LAEA_LON0_DEG);

    private Projections() {
    }

    /** Пряме перетворення в ETRS89 / LAEA Europe (EPSG:3035): (φ, λ) → (E, N). */
    public static double[] etrsLaeaForward(double lat, double lon) {
        return laeaForward(GRS80, LAT0, LON0, IoConstants.ETRS_LAEA_FALSE_EASTING,
                IoConstants.ETRS_LAEA_FALSE_NORTHING, lat, lon);
    }

    /** Обернене перетворення з ETRS89 / LAEA Europe (EPSG:3035): (E, N) → {φ, λ}. */
    public static double[] etrsLaeaInverse(double easting, double northing) {
        return laeaInverse(GRS80, LAT0, LON0, IoConstants.ETRS_LAEA_FALSE_EASTING,
                IoConstants.ETRS_LAEA_FALSE_NORTHING, easting, northing);
    }

    /**
     * Lambert Azimuthal Equal Area, косий аспект, пряме перетворення (IOGP, 2019, GN 7-2, розд. 3.3.2, с. 78):
     * E = FE + B·D·cos β·sin(λ − λ₀), N = FN + (B/D)·[cos β₀ sin β − sin β₀ cos β cos(λ − λ₀)],
     * B = R_q·{2/[1 + sin β₀ sin β + cos β₀ cos β cos(λ − λ₀)]}^½,
     * D = a·cos φ₀/(1 − e² sin² φ₀)^½ / (R_q cos β₀), β = asin(q/q_p).
     *
     * @return {E, N}, м
     */
    public static double[] laeaForward(Ellipsoid el, double lat0, double lon0, double falseEasting,
                                       double falseNorthing, double lat, double lon) {
        Laea p = new Laea(el, lat0);
        double beta = Math.asin(el.q(lat) / p.qp);
        double dl = lon - lon0;
        double b = p.rq * Math.sqrt(2.0 / (1.0 + Math.sin(p.beta0) * Math.sin(beta)
                + Math.cos(p.beta0) * Math.cos(beta) * Math.cos(dl)));
        double e = falseEasting + b * p.d * Math.cos(beta) * Math.sin(dl);
        double n = falseNorthing + (b / p.d) * (Math.cos(p.beta0) * Math.sin(beta)
                - Math.sin(p.beta0) * Math.cos(beta) * Math.cos(dl));
        return new double[] {e, n};
    }

    /**
     * Lambert Azimuthal Equal Area, обернене перетворення (IOGP, 2019, GN 7-2, розд. 3.3.2, с. 79):
     * ρ = {[(E − FE)/D]² + [D(N − FN)]²}^½, C = 2 asin[ρ/(2R_q)],
     * β′ = asin[cos C sin β₀ + D(N − FN) sin C cos β₀/ρ],
     * φ = β′ + (e²/3 + 31e⁴/180 + 517e⁶/5040) sin 2β′ + (23e⁴/360 + 251e⁶/3780) sin 4β′ + (761e⁶/45360) sin 6β′,
     * λ = λ₀ + atan2[(E − FE) sin C, D ρ cos β₀ cos C − D²(N − FN) sin β₀ sin C].
     *
     * @return {φ, λ}, рад
     */
    public static double[] laeaInverse(Ellipsoid el, double lat0, double lon0, double falseEasting,
                                       double falseNorthing, double easting, double northing) {
        Laea p = new Laea(el, lat0);
        double de = easting - falseEasting;
        double dn = northing - falseNorthing;
        double rho = Math.hypot(de / p.d, p.d * dn);
        if (rho == 0.0) {
            return new double[] {lat0, lon0};
        }
        double c = 2.0 * Math.asin(rho / (2.0 * p.rq));
        double betaP = Math.asin(Math.cos(c) * Math.sin(p.beta0) + p.d * dn * Math.sin(c) * Math.cos(p.beta0) / rho);
        double e2 = el.e2();
        double e4 = e2 * e2;
        double e6 = e4 * e2;
        double lat = betaP
                + (e2 / 3.0 + 31.0 * e4 / 180.0 + 517.0 * e6 / 5040.0) * Math.sin(2.0 * betaP)
                + (23.0 * e4 / 360.0 + 251.0 * e6 / 3780.0) * Math.sin(4.0 * betaP)
                + (761.0 * e6 / 45360.0) * Math.sin(6.0 * betaP);
        double lon = lon0 + Math.atan2(de * Math.sin(c),
                p.d * rho * Math.cos(p.beta0) * Math.cos(c) - p.d * p.d * dn * Math.sin(p.beta0) * Math.sin(c));
        return new double[] {lat, lon};
    }

    /**
     * Cylindrical Equal Area на еліпсоїді, нормальний аспект, пряме перетворення (Snyder, 1987,
     * рівн. 10-13…10-15): k₀ = cos φ_s/(1 − e² sin² φ_s)^½, x = a·k₀·(λ − λ₀), y = a·q/(2k₀).
     *
     * @param latStandard стандартна паралель φ_s (для GLHYMPS 2.0 — 0)
     * @return {x, y}, м
     */
    public static double[] ceaForward(Ellipsoid el, double latStandard, double lon0, double lat, double lon) {
        double s = Math.sin(latStandard);
        double k0 = Math.cos(latStandard) / Math.sqrt(1.0 - el.e2() * s * s);
        return new double[] {el.a() * k0 * (lon - lon0), el.a() * el.q(lat) / (2.0 * k0)};
    }

    /** Сталі косого аспекту LAEA для заданого еліпсоїда і широти початку (GN 7-2, розд. 3.3.2). */
    private static final class Laea {
        final double qp;
        final double rq;
        final double beta0;
        final double d;

        Laea(Ellipsoid el, double lat0) {
            qp = el.q(Math.PI / 2);
            rq = el.a() * Math.sqrt(qp / 2.0);
            beta0 = Math.asin(el.q(lat0) / qp);
            double s0 = Math.sin(lat0);
            d = el.a() * (Math.cos(lat0) / Math.sqrt(1.0 - el.e2() * s0 * s0)) / (rq * Math.cos(beta0));
        }
    }
}
