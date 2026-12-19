package ua.geodesy.gracegw.gnss;

/** Пороги й параметри модуля {@code gnss} з поясненнями. */
public final class GnssConstants {

    private GnssConstants() {
    }

    /**
     * Країни (ISO 3166-1 alpha-2), станції яких не використовуються: Російська Федерація. Джерела даних установ
     * Російської Федерації в проєкті не використовуються (рішення 19.12.2026, docs/decisions.md). Країну станції
     * визначають за кодом ISO 3166-2 області Natural Earth admin-1, тож станції АР Крим і м. Севастополя
     * належать Україні й лишаються.
     */
    public static final java.util.Set<String> EXCLUDED_COUNTRIES = java.util.Set.of("RU");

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
