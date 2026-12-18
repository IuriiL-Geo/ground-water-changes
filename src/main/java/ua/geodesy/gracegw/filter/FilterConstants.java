package ua.geodesy.gracegw.filter;

/** Константи пакета {@code filter} з поясненнями. */
public final class FilterConstants {

    private FilterConstants() {
    }

    /** Типовий радіус фільтра Гауса (півширина ядра), м: ефективна роздільність GRACE ≈ 300 км (docs/plan.md). */
    public static final double DEFAULT_GAUSS_RADIUS = 300e3;

    /**
     * Запас для старту ланцюгового дробу ваг Гауса: N₀² = N² + GAUSS_TAIL_SCALE·b. Похибка стартового
     * значення ρ = 0 загасає як Πρₙ² ≈ exp(−(N₀² − N²)/b) (βₙ ≈ exp(−n²/(2b)) для n ≪ b), тож множник 40
     * дає загасання e^(−40) ≈ 4·10⁻¹⁸ — нижче за точність double.
     */
    public static final double GAUSS_TAIL_SCALE = 40.0;

    /** Додатковий запас степенів до N₀ (для малих b, коли N₀ близьке до N). */
    public static final int GAUSS_TAIL_EXTRA = 10;

    /**
     * Півширина вікна декореляції для m = 0: h = round(15·e^(−m/10)), тобто ширина 2h+1 ≈ 30·e^(−m/10) + 1
     * (Swenson &amp; Wahr, 2006, ширина вікна w = A·e^(−m/K) + 1, A = 30 [перевірити]; gravity-toolkit
     * destripe_harmonics, коміт 4eb733df).
     */
    public static final double DESTRIPE_HALF_WIDTH_SCALE = 15.0;

    /** Масштаб K спадання ширини вікна з порядком m (Swenson &amp; Wahr, 2006, K = 10 [перевірити]). */
    public static final double DESTRIPE_DECAY_ORDER = 10.0;

    /** Найменша півширина вікна: 2, тобто щонайменше 5 точок (Swenson &amp; Wahr, 2006 [перевірити]). */
    public static final int DESTRIPE_MIN_HALF_WIDTH = 2;

    /** Степінь ковзного полінома за n: квадратичний (Swenson &amp; Wahr, 2006 [перевірити]). */
    public static final int DESTRIPE_POLYNOMIAL_DEGREE = 2;

    /**
     * Перший порядок, до якого застосовують декореляцію: m ≥ 5 (gravity-toolkit). Нижчі порядки містять
     * переважно сигнал великого масштабу, а смуги проявляються з середніх порядків
     * (Swenson &amp; Wahr, 2006 [перевірити значення m₀]).
     */
    public static final int DESTRIPE_START_ORDER = 5;

    /** Мітка порядку байтів у форматі BIN R. Rietbroek: символи «BI» як uint16 у малому кінці (read_BIN.m). */
    public static final int BIN_ENDIAN_MARK = 18754;

    /** Довжина решти рядка версії після «BI» (наприклад, «NV2.1 »), байт. */
    public static final int BIN_VERSION_LENGTH = 6;

    /** Довжина поля типу матриці (наприклад, «BDFULLV0»), байт. */
    public static final int BIN_TYPE_LENGTH = 8;

    /** Довжина опису матриці, байт. */
    public static final int BIN_DESCRIPTION_LENGTH = 80;

    /** Довжина рядка readme у версіях &gt; 2.1, байт. */
    public static final int BIN_README_LENGTH = 80;

    /** Довжина мітки метаданих і опису елемента сторони матриці, байт. */
    public static final int BIN_LABEL_LENGTH = 24;
}
