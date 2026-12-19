package ua.geodesy.gracegw.io;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Константи форматів вхідних файлів і часових шкал. */
final class IoConstants {

    private IoConstants() {
    }

    /** Початок відліку модифікованої юліанської дати: MJD 0 = 1858-11-17 00:00 UTC (MJD = JD − 2 400 000,5). */
    static final LocalDateTime MJD_EPOCH = LocalDateTime.of(1858, 11, 17, 0, 0);

    /** Секунд у добі (шкала UTC без урахування високосних секунд — для середин місячних інтервалів неістотно). */
    static final double SECONDS_PER_DAY = 86_400.0;

    /** Ключ рядка коефіцієнтів у файлах GSM і TN-13 (GRACE L2 Handbook, формат GRCOF2). */
    static final String GRCOF2 = "GRCOF2";

    /** Сигми C20 і C30 у TN-14 подано в одиницях 10⁻¹⁰ (заголовок TN-14, колонки 5 і 8). */
    static final double TN14_SIGMA_SCALE = 1e-10;

    /** Рядок, що завершує заголовок TN-13 (порівняння без урахування регістру, за початком рядка). */
    static final String TN13_END_OF_HEADER = "end of header";

    /** Рядок, після якого в TN-14 починаються дані. */
    static final String TN14_END_OF_HEADER = "Product:";

    /** Найменша кількість полів рядка GRCOF2: ключ, n, m, C, S, σC, σS, початок, кінець. */
    static final int GRCOF2_MIN_FIELDS = 9;

    /** Кількість полів рядка даних TN-14 (формат F7.1,F10.4,E22.13,2F8.4,E22.13,2F8.4,F8.1,F10.4). */
    static final int TN14_FIELDS = 10;

    // ---- Запис сіток netCDF-3 ----

    /**
     * Початок відліку часу в записаних файлах netCDF: 2002-01-01 00:00 UTC — той самий, що в масконах
     * JPL і CSR RL06.3, тож час власних сіток і масконів збігається числами.
     */
    static final LocalDateTime NC_TIME_EPOCH = LocalDateTime.of(2002, 1, 1, 0, 0);

    /** Атрибут {@code units} часу за конвенцією CF (розд. 4.4) для {@link #NC_TIME_EPOCH}. */
    static final String NC_TIME_UNITS = "days since 2002-01-01 00:00:00";

    /** Версія конвенцій CF, якій відповідають записані файли. */
    static final String CF_CONVENTIONS = "CF-1.8";

    /**
     * Значення атрибута {@code node_offset}, що означає реєстрацію за клітинками (pixel registration)
     * у форматі сіток GMT (GMT Technical Reference, «Grid registration»; 0 — за вузлами).
     */
    static final int GMT_PIXEL_REGISTRATION = 1;

    /** Каталог сирих даних (лише читання, CLAUDE.md): записувати туди заборонено. */
    static final String RAW_DATA_PARENT = "data";
    static final String RAW_DATA_DIR = "raw";

    // ---- Текстові часові ряди ----

    /** Формат десяткового року: 6 знаків після коми — роздільність 10⁻⁶ року ≈ 32 с. */
    static final String TS_DECIMAL_YEAR_FORMAT = "%.6f";

    /** Формат значень (мм EWH): 3 знаки — 1 мкм, значно менше за похибку GRACE (~10 мм). */
    static final String TS_VALUE_FORMAT = "%.3f";

    // ---- Читання сіток netCDF ----

    /**
     * Відносний допуск рівномірності координат (частка кроку). Координати у файлах бувають float32
     * (відносна точність ~6·10⁻⁸, для 360° — ~2·10⁻⁵°), тому 10⁻⁴ кроку відрізняє округлення від
     * справді нерівномірної осі.
     */
    static final double COORDINATE_STEP_TOLERANCE = 1e-4;

    /**
     * Допуск рівномірності осей типу float32 в одиницях останнього розряду значення: два округлення
     * (запис координати у float і її обчислення в програмі, що створила файл).
     */
    static final double FLOAT_ULP_TOLERANCE = 2.0;

    /** Множники переведення одиниць еквівалентної водної товщі в мм (атрибут {@code units}, нижній регістр). */
    static final Map<String, Double> MM_PER_UNIT = Map.of(
            "mm", 1.0, "millimeters", 1.0, "millimetres", 1.0,
            "cm", 10.0, "centimeters", 10.0, "centimetres", 10.0,
            "m", 1000.0, "meters", 1000.0, "metres", 1000.0);

    /**
     * Календарі CF (розд. 4.4.1), тотожні григоріанському для дат після 1582 р. — єдині, що мають сенс
     * для даних GRACE і моделей; решта (noleap, 360_day тощо) — помилка.
     */
    static final Set<String> CF_STANDARD_CALENDARS = Set.of(
            "standard", "gregorian", "proleptic_gregorian");

    // ---- Маскони ----

    /** Змінна EWH у масконах JPL і CSR. */
    static final String MASCON_EWH_VARIABLE = "lwe_thickness";

    /**
     * Запис густини води в глобальних атрибутах масконів (JPL — postprocess_2, CSR — postprocess_1):
     * «Water density used to convert to equivalent water height: 1025 kg/m^3».
     */
    static final Pattern MASCON_DENSITY_PATTERN = Pattern.compile(
            "Water density used to convert to equivalent water height:\\s*([0-9]+(?:\\.[0-9]+)?)\\s*kg/m",
            Pattern.CASE_INSENSITIVE);

    // ---- ESRI Shapefile і dBASE (ESRI Shapefile Technical Description, 1998) ----

    /** Код файлу .shp у байтах 0–3 (великий порядок байтів). */
    static final int SHP_FILE_CODE = 9994;

    /** Довжина заголовка файлу .shp, байти. */
    static final int SHP_HEADER_LENGTH = 100;

    /** Зміщення довжини файлу (у 16-бітних словах, великий порядок байтів) у заголовку .shp. */
    static final int SHP_FILE_LENGTH_OFFSET = 24;

    /** Байтів в одному 16-бітному слові — одиниці довжин у заголовках .shp. */
    static final int SHP_WORD_BYTES = 2;

    /** Типи фігур: нульова, полігон, полігон із Z, полігон із M (решта — помилка). */
    static final int SHP_NULL = 0;
    static final Set<Integer> SHP_POLYGON_TYPES = Set.of(5, 15, 25);

    /** Заголовок запису .shp (номер і довжина вмісту, великий порядок байтів), байти. */
    static final int SHP_RECORD_HEADER_BYTES = 8;

    /** Запис індексу .shx: зміщення запису і довжина вмісту в 16-бітних словах (ESRI, 1998, с. 23), байти. */
    static final int SHX_ENTRY_BYTES = 8;

    /** Довжина рамки фігури (4 значення double), байти — пропускається. */
    static final int SHP_BOX_BYTES = 32;

    /** dBASE: зміщення кількості записів, довжини заголовка і довжини запису; довжина опису поля. */
    static final int DBF_RECORD_COUNT_OFFSET = 4;
    static final int DBF_HEADER_LENGTH_OFFSET = 8;
    static final int DBF_RECORD_LENGTH_OFFSET = 10;
    static final int DBF_FIELD_DESCRIPTOR_LENGTH = 32;
    static final int DBF_FIELD_NAME_LENGTH = 11;
    static final int DBF_FIELD_TYPE_OFFSET = 11;
    static final int DBF_FIELD_LENGTH_OFFSET = 16;
    static final int DBF_FIELD_DECIMALS_OFFSET = 17;

    /** Кінець описів полів у заголовку .dbf. */
    static final byte DBF_HEADER_TERMINATOR = 0x0D;

    // ---- Еліпсоїди і проєкції (свердловини EUGM, GLHYMPS 2.0) ----

    /** Еліпсоїд GRS 80: a, м, і 1/f (IOGP, 2019, GN 7-2, приклад розд. 3.3.2; EPSG:7019). */
    static final double GRS80_A = 6_378_137.0;
    static final double GRS80_INV_F = 298.257222101;

    /** Еліпсоїд WGS 84: a, м, і 1/f (EPSG:7030); у ньому задано проєкцію GLHYMPS 2.0 (файл GLHYMPS.prj). */
    static final double WGS84_A = 6_378_137.0;
    static final double WGS84_INV_F = 298.257223563;

    /**
     * Параметри ETRS89 / LAEA Europe (EPSG:3035), у якій подано координати EUGM (стовпці xutm, yutm):
     * широта і довгота початку, градуси, хибні східна і північна координати, м (IOGP, 2019, GN 7-2, с. 79).
     */
    static final double ETRS_LAEA_LAT0_DEG = 52.0;
    static final double ETRS_LAEA_LON0_DEG = 10.0;
    static final double ETRS_LAEA_FALSE_EASTING = 4_321_000.0;
    static final double ETRS_LAEA_FALSE_NORTHING = 3_210_000.0;

    // ---- EUGM (Gomez et al., 2026; README.md набору) ----

    /** Назви стовпців метаданих пунктів EUGM_mp.csv. */
    static final String EUGM_ID = "id_mp";
    static final String EUGM_X = "xutm";
    static final String EUGM_Y = "yutm";
    static final String EUGM_ELEVATION = "elevation";
    static final String EUGM_PROVIDER = "relatedParty";
    static final String EUGM_DEPTH = "depth";
    static final String EUGM_AQUIFER = "RelatedAquifer";
    static final String EUGM_AQUIFER_MEDIA = "AquiferMediaType";
    static final String EUGM_AQUIFER_TYPE = "AquiferType";

    /** Стовпці рядів EUGM_gwl.csv: час (перший день місяця) і рівень після вилучення викидів, м н. р. м. */
    static final String EUGM_TIME = "TimeInstant";
    static final String EUGM_VALUE = "Value";
}
