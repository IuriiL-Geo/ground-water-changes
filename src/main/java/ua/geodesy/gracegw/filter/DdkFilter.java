package ua.geodesy.gracegw.filter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Рівні фільтра DDK (Kusche et al., 2009) і завантаження їх матриць з {@code data/raw/ddk}
 * (scripts/download/ddk.sh). Матриця W будується з блочно-діагонального наближення нормальної системи
 * GRACE (серпень 2003 р.) і моделі сигналу зі степеневим законом α·n⁴ (README репозиторію GRACE-filter);
 * що менше α, то слабше згладжування.
 */
public final class DdkFilter {

    /** Рівень фільтра: DDK1 — найсильніше згладжування, DDK8 — найслабше. */
    public enum Level {
        DDK1("1d14", 1e14),
        DDK2("1d13", 1e13),
        DDK3("1d12", 1e12),
        DDK4("5d11", 5e11),
        DDK5("1d11", 1e11),
        DDK6("5d10", 5e10),
        DDK7("1d10", 1e10),
        DDK8("5d9", 5e9);

        private final String code;
        private final double alpha;

        Level(String code, double alpha) {
            this.code = code;
            this.alpha = alpha;
        }

        /** Ім'я файлу матриці. */
        public String fileName() {
            return "Wbd_2-120.a_" + code + "p_4";
        }

        /** Множник α степеневого закону сигналу α·n⁴. */
        public double alpha() {
            return alpha;
        }
    }

    private static final Map<Path, DdkMatrix> CACHE = new ConcurrentHashMap<>();

    private DdkFilter() {
    }

    /**
     * Матриця рівня з каталогу (кешується: файл ≈ 9,8 МБ).
     *
     * @param level рівень
     * @param dir каталог з файлами {@code Wbd_*}
     * @return матриця
     * @throws IOException помилка читання
     */
    public static DdkMatrix load(Level level, Path dir) throws IOException {
        Path file = dir.resolve(level.fileName()).toAbsolutePath().normalize();
        DdkMatrix cached = CACHE.get(file);
        if (cached != null) {
            return cached;
        }
        DdkMatrix m = DdkMatrix.read(file);
        CACHE.put(file, m);
        return m;
    }
}
