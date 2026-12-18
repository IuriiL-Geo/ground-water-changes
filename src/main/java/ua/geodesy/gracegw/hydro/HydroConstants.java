package ua.geodesy.gracegw.hydro;

/** Константи модуля hydro (маски регіонів, басейни, моделі суші) з поясненнями. */
public final class HydroConstants {

    private HydroConstants() {
    }

    /**
     * Середній радіус Землі R₁ = (2a + b)/3 для еліпсоїда GRS80, м (Moritz, 2000, Geodetic Reference
     * System 1980, J. Geodesy 74, розд. 4 [перевірити]). Використовується лише для площ масок;
     * похибка сферичного наближення площі регіону — десяті частки відсотка.
     */
    public static final double EARTH_MEAN_RADIUS = 6_371_008.7714;

    /**
     * Типова кількість підточок маски вздовж кожної осі клітинки (10 × 10 = 100 підточок): похибка частки
     * клітинки, перетятої межею, — до 1/10, а площі регіону — значно менша, бо похибки по краю
     * взаємно гасяться.
     */
    public static final int MASK_SUBDIVISIONS = 10;

    /** Повний кут за довготою, градуси; довготи полігонів приводяться до [−180°, 180°). */
    static final double FULL_CIRCLE_DEG = 360.0;
    static final double HALF_CIRCLE_DEG = 180.0;

    // ---- HydroBASINS v1c (Lehner & Grill, 2013; HydroBASINS Technical Documentation v1c) ----

    /** Атрибут ідентифікатора полігона. */
    public static final String HYBAS_ID = "HYBAS_ID";

    /** Атрибут ідентифікатора наступного полігона вниз за течією. */
    public static final String HYBAS_NEXT_DOWN = "NEXT_DOWN";

    /** Значення NEXT_DOWN для гирла (стік в океан або безстічна западина). */
    public static final long HYBAS_OUTLET = 0L;
}
