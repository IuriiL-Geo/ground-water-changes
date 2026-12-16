package ua.geodesy.gracegw.sh;

/**
 * Числові константи пакета {@code sh}. Фізичних констант тут немає — лише параметри
 * арифметики та ітераційних алгоритмів.
 */
final class ShConstants {

    private ShConstants() {
    }

    /**
     * Показник основи X-чисел: B = 2^960 (Fukushima, 2012, розд. «X-numbers» [номер рівняння перевірити]).
     * Вибрано так, щоб B^(±1/2) = 2^(±480) і добуток двох нормованих мантис
     * (|x| < 2^480) разом із коефіцієнтом рекурсії не виходив за межі double (2^1023).
     */
    static final int XNUMBER_RADIX_EXPONENT = 960;

    /** B = 2^960. */
    static final double XNUMBER_RADIX = Math.scalb(1.0, XNUMBER_RADIX_EXPONENT);

    /** B⁻¹ = 2^-960. */
    static final double XNUMBER_RADIX_INVERSE = Math.scalb(1.0, -XNUMBER_RADIX_EXPONENT);

    /** B^(1/2) = 2^480 — верхня межа нормованої мантиси (не включно). */
    static final double XNUMBER_SQRT_RADIX = Math.scalb(1.0, XNUMBER_RADIX_EXPONENT / 2);

    /** B^(-1/2) = 2^-480 — нижня межа нормованої мантиси (включно). */
    static final double XNUMBER_SQRT_RADIX_INVERSE = Math.scalb(1.0, -XNUMBER_RADIX_EXPONENT / 2);

    /**
     * Збіжність методу Ньютона для вузлів Гауса–Лежандра: крок, менший за 4 ulp(1),
     * уже не змінює вузол у межах точності double.
     */
    static final double NEWTON_TOLERANCE = 4.0 * Math.ulp(1.0);

    /**
     * Межа кількості ітерацій Ньютона. З наближенням Трікомі збіжність квадратична,
     * зазвичай 3–5 ітерацій; межа — лише захист від зациклення.
     */
    static final int NEWTON_MAX_ITERATIONS = 100;

    /** Повне коло, градуси: межа охоплення сітки за довготою. */
    static final double FULL_CIRCLE_DEG = 360.0;

    /** Північний полюс, градуси широти: межа допустимих широт сітки. */
    static final double NORTH_POLE_DEG = 90.0;

    /**
     * Відносний допуск кратності меж сітки кроку: |k − round(k)| ≤ допуск, де k = (межа₂ − межа₁)/крок.
     * Покриває похибки десяткового запису кроків на кшталт 0,1° чи 0,25°, але не справжню некратність.
     */
    static final double GRID_STEP_TOLERANCE = 1e-9;

    /**
     * Запас вузлів квадратури Гауса–Лежандра понад ω = (N+1)·Δθ/2 в {@link IntegratedLegendre}.
     * Похибка спадає як (e·ω/(8K))^{2K}: для вузьких смуг (ω ≲ 1) уже 10 вузлів дають ~10⁻³⁰,
     * для широких — множник ≤ (e/8)^{2K}. Подвоєння K змінює результат на рівні округлення
     * (тест IntegratedLegendreTest.doublingNodesDoesNotChangeResult).
     */
    static final int INTEGRATED_LEGENDRE_EXTRA_NODES = 10;
}
