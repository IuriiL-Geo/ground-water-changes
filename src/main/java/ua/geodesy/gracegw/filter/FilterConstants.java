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
}
