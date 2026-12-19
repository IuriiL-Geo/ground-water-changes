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

    /**
     * Групи областей для гіпотези Г3 (план, розд. 2: «центральні та південні області»), коди ISO 3166-2
     * (атрибут {@code iso_3166_2} Natural Earth 1:10m admin-1). Маски перетинаються з кордоном України
     * admin-0 ({@link StudyRegions#masks}).
     * <ul>
     *   <li>{@code central}: Вінницька (UA-05), Кіровоградська (UA-35), Черкаська (UA-71), Полтавська (UA-53),
     *       Дніпропетровська (UA-12);</li>
     *   <li>{@code south}: Одеська (UA-51), Миколаївська (UA-48), Херсонська (UA-65), Запорізька (UA-23);</li>
     *   <li>{@code south_crimea}: південь разом з АР Крим (UA-43) і м. Севастополем (UA-40). Основним є варіант
     *       без півострова лише з технічної причини: вузький півострів оточений морем, і після фільтра сигнал
     *       над ним визначає витік з моря та сусідніх областей.</li>
     * </ul>
     */
    public static final java.util.Map<String, java.util.List<String>> OBLAST_GROUPS = orderedGroups();

    private static java.util.Map<String, java.util.List<String>> orderedGroups() {
        java.util.Map<String, java.util.List<String>> m = new java.util.LinkedHashMap<>();
        m.put(StudyRegions.CENTRAL, java.util.List.of("UA-05", "UA-35", "UA-71", "UA-53", "UA-12"));
        m.put(StudyRegions.SOUTH, java.util.List.of("UA-51", "UA-48", "UA-65", "UA-23"));
        m.put(StudyRegions.SOUTH_CRIMEA, java.util.List.of("UA-51", "UA-48", "UA-65", "UA-23", "UA-43", "UA-40"));
        return java.util.Collections.unmodifiableMap(m);
    }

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

    // ---- Моделі суші ----

    /**
     * Товщини 4 шарів ґрунту ERA5-Land (0–7, 7–28, 28–100, 100–289 см), м — ті самі, що в схемі HTESSEL
     * моделі IFS ECMWF (Muñoz-Sabater et al., 2021, ESSD 13, розд. 2 [перевірити]). Об'ємна волога θ (м³/м³)
     * переводиться в шар води θ·Δz.
     */
    static final double[] ERA5_LAYER_THICKNESS_M = {0.07, 0.21, 0.72, 1.89};

    /**
     * Множник для полів GLDAS у кг/м²: шар води 1 кг/м² = 1 мм при ρw = 1000 кг/м³
     * (PhysicalConstants.RHO_WATER).
     */
    static final double KG_PER_M2_TO_MM = 1.0;

    // ---- Поверхневі води (водосховища) ----

    /** Множник км²·м → км³: шар 1 м на площі 1 км² — це 10⁶ м³ = 10⁻³ км³. */
    static final double KM2_M_TO_KM3 = 1e-3;

    /**
     * Найдовший пропуск місячного ряду рівня, що заповнюється лінійною інтерполяцією, місяців; довші
     * пропуски й місяці поза рядом заповнюються середнім сезонним ходом (рішення — docs/decisions.md).
     */
    public static final int SWS_MAX_GAP_MONTHS = 2;

    /**
     * Перший місяць, що не входить у кліматологію водосховищ: з 2022 р. режим каскаду порушено
     * повномасштабним вторгненням (окупація Каховського водосховища, знищення греблі 6.06.2023 р.),
     * тому сезонний хід і опорний рівень беруться з років до 2022 р.
     */
    public static final java.time.YearMonth SWS_CLIMATOLOGY_END = java.time.YearMonth.of(2022, 1);

    /** Множник км³ → м³. */
    static final double KM3_TO_M3 = 1e9;

    /** Множник м → мм. */
    static final double M_TO_MM = 1e3;

    /** Кількість календарних місяців. */
    static final int MONTHS_PER_YEAR = 12;

    // ---- Свердловини (EUGM) і питома водовіддача ----

    /**
     * Найбільша глибина свердловини, м: глибші пункти частіше відкривають напірні горизонти, рівень яких
     * не відповідає зміні запасів безнапірного горизонту (рішення — docs/decisions.md).
     */
    public static final double WELL_MAX_DEPTH_M = 50.0;

    /** Найменша кількість місяців ряду з початку ери GRACE ({@link #GRACE_FIRST_MONTH}). */
    public static final int WELL_MIN_MONTHS = 120;

    /**
     * Найменша частка місяців опорного періоду з вимірами, щоб аномалії відраховувати від нього; інакше —
     * від середнього всього ряду (з позначкою).
     */
    public static final double WELL_MIN_REFERENCE_FRACTION = 0.7;

    /** Найбільше запізнення, місяців, у взаємній кореляції GWSA і рівнів свердловин. */
    public static final int WELL_MAX_LAG_MONTHS = 12;

    /** Перший місяць місячних розв'язків GRACE (квітень 2002 р.). */
    public static final java.time.YearMonth GRACE_FIRST_MONTH = java.time.YearMonth.of(2002, 4);

    /** Відсотки → частки (таблиця Johnson, 1967, подає водовіддачу у відсотках). */
    static final double PERCENT = 100.0;

    /**
     * Товщина шару кореневої зони ESA CCI SM / C3S (змінна rzsm_1m, 0–1 м; Pasik et al., 2023), м:
     * об'ємна волога × товщина × 1000 мм/м = шар води, мм.
     */
    public static final double CCI_ROOT_ZONE_THICKNESS_M = 1.0;

    /**
     * Найменша частка площі регіону з даними CCI SM, за якої місячне середнє ще обчислюється. Узимку
     * (мерзлий ґрунт, сніг) і в лісах супутникових визначень немає; середнє по меншій частині регіону
     * зміщене до відкритих ділянок, тож такий місяць вважається пропуском.
     */
    public static final double CCI_MIN_COVERAGE = 0.5;
}
