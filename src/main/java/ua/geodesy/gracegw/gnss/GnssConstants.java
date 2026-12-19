package ua.geodesy.gracegw.gnss;

/** Пороги й параметри модуля {@code gnss} з поясненнями. */
public final class GnssConstants {

    private GnssConstants() {
    }

    /**
     * Країни (ISO 3166-1 alpha-2), станції яких не використовуються: Російська Федерація. Джерела даних установ
     * Російської Федерації в проєкті не використовуються (рішення 19.12.2026, docs/decisions.md). Країну станції
     * визначають за кодом ISO 3166-2 області Natural Earth admin-1, тож станції АР Крим і м. Севастополя
     * (тимчасово окуповані території України) належать Україні; їхні дані обмежує {@link OccupiedTerritories}.
     */
    public static final java.util.Set<String> EXCLUDED_COUNTRIES = java.util.Set.of("RU");

    /**
     * Межа даних станцій на територіях, тимчасово окупованих Російською Федерацією з 2014 р., джерело яких не
     * підтверджено як міжнародне чи українське ({@link #INTERNATIONAL_SOURCE}): 20 лютого 2014 р. (Закон України
     * № 1207-VII «Про забезпечення прав і свобод громадян та правовий режим на тимчасово окупованій території
     * України», ст. 1 [перевірити]). Для окремих районів Донецької й Луганської областей фактична окупація
     * почалася пізніше; єдина рання межа консервативна.
     */
    public static final java.time.LocalDate OCCUPATION_2014 = java.time.LocalDate.of(2014, 2, 20);

    /**
     * Межа для територій, окупованих після початку повномасштабного вторгнення РФ 24 лютого 2022 р.
     * (консервативно: дати окупації окремих громад пізніші).
     */
    public static final java.time.LocalDate OCCUPATION_2022 = java.time.LocalDate.of(2022, 2, 24);

    /**
     * Станції на тимчасово окупованих територіях України, дані яких надходять з міжнародних мереж від
     * українських або міжнародних операторів (перевірено 19.12.2026 за журналами станцій EPN та IGS і заголовками
     * RINEX на сторінках NGL). Ці дані використовуються повністю: територія українська, джерело не російське.
     */
    public static final java.util.Map<String, String> INTERNATIONAL_SOURCE = java.util.Map.of(
            "CRAO", "IGS; агенція в RINEX — MIT, відповідальна — UNAVCO; центри даних JPL, CDDIS",
            "KTVL", "EPN з 2010 р.; власник — ГАО НАН України; центри даних BKG, BEV",
            "EVPA", "EPN до 31.03.2014; власник — ГАО НАН України",
            "ALCI", "EPN до 12.07.2014; власник — НДІГК (Науково-дослідний інститут геодезії і картографії)");

    /** Області (ISO 3166-2), повністю тимчасово окуповані з 2014 р.: АР Крим, м. Севастополь. */
    public static final java.util.Set<String> OCCUPIED_2014_OBLASTS = java.util.Set.of("UA-43", "UA-40");

    /**
     * Області, частково окуповані (з 2014 або 2022 р., у тому числі пізніше звільнені частини): Донецька,
     * Луганська, Запорізька, Херсонська, Харківська, Миколаївська, Київська, Чернігівська, Сумська. Кожну станцію
     * в них розглянуто поіменно ({@link #OCCUPIED_STATIONS}, {@link #NOT_OCCUPIED_STATIONS}); нова станція без
     * рішення — помилка.
     */
    public static final java.util.Set<String> PARTLY_OCCUPIED_OBLASTS = java.util.Set.of("UA-14", "UA-09", "UA-23",
            "UA-65", "UA-63", "UA-48", "UA-32", "UA-74", "UA-59");

    /** Станції частково окупованих областей на окупованій території: межа даних. ALCI — Алчевськ; MARP — Маріуполь. */
    public static final java.util.Map<String, java.time.LocalDate> OCCUPIED_STATIONS = java.util.Map.of(
            "ALCI", OCCUPATION_2014, "MARP", OCCUPATION_2022);

    /**
     * Станції частково окупованих областей, що не були на окупованій території: Харків (KHAR, SURE), Запоріжжя
     * (ZPRS), Миколаїв (MIKL), Чернігів (CNIV), Прилуки (PRYL).
     */
    public static final java.util.Set<String> NOT_OCCUPIED_STATIONS = java.util.Set.of("KHAR", "SURE", "ZPRS",
            "MIKL", "CNIV", "PRYL");

    /**
     * Множник інтерквартильного розмаху для викидів: залишок поза [Q1 − 3·IQR, Q3 + 3·IQR] вилучається
     * (так само очищено ряди Klos et al., 2026, ESSD 18, розд. 2.3, крок 2, с. 9060).
     */
    public static final double IQR_FACTOR = 3.0;

    /** Найбільша кількість ітерацій «оцінка моделі — вилучення викидів». */
    public static final int MAX_OUTLIER_ITERATIONS = 10;

    /** Квартилі для IQR. */
    static final double Q1 = 0.25;
    static final double Q3 = 0.75;

    /**
     * Стрибки NGL ближчі за стільки діб до попереднього об'єднуються в один: заміна антени, приймача й обтічника
     * часто записані окремими рядками з різницею в кілька діб, а за коротким відрізком стрибок не оцінити.
     */
    public static final int MIN_STEP_SEPARATION_DAYS = 30;

    /** Найменша кількість добових розв'язків у місяці для місячного середнього (≈ половина місяця). */
    public static final int MIN_DAYS_PER_MONTH = 15;

    /** Найменша тривалість ряду в період GRACE/GRACE-FO, роки: менше — річна гармоніка ненадійна. */
    public static final double MIN_YEARS = 5.0;

    /** Найменша кількість місяців з даними ГНСС і прогнозом для порівняння (5 років). */
    public static final int MIN_MONTHS = 60;

    /** Переведення σ і висот NGL з метрів у міліметри. */
    static final double MM_PER_M = 1000.0;

    /** Перевід у відсотки. */
    static final double PERCENT = 100.0;
}
