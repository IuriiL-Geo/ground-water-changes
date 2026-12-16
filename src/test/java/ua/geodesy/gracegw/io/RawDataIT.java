package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Перевірка читачів на всіх завантажених даних {@code data/raw/grace}
 * (сценарій {@code scripts/download/grace_l2_isdc.sh}). Звичайний {@code ./mvnw test} цей клас не
 * запускає (суфікс IT); запуск: {@code ./mvnw test -Dtest=RawDataIT}. Без даних тест пропускається.
 */
class RawDataIT {

    private static final Path RAW = Path.of("data/raw/grace");
    private static final double GM = 3.986004415e14;
    private static final Set<Double> RADII = Set.of(6378136.3, 6378136.46);
    private static final Map<String, Integer> DEGREE = Map.of("BA01", 60, "BB01", 96);

    @Test
    void allGsmFilesAreReadable() throws IOException {
        assumeTrue(Files.isDirectory(RAW.resolve("L2")), "немає data/raw/grace/L2");
        List<String> errors = new ArrayList<>();
        Map<String, Integer> counts = new TreeMap<>();
        Map<String, Set<String>> tides = new TreeMap<>();
        Map<String, Set<Double>> radii = new TreeMap<>();
        Map<String, Set<YearMonth>> months = new TreeMap<>();
        List<String> overlaps = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        List<Path> dirs;
        try (Stream<Path> s = Files.list(RAW.resolve("L2"))) {
            dirs = s.flatMap(c -> {
                try {
                    return Files.list(c).toList().stream();
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }).sorted().toList();
        }
        for (Path dir : dirs) {
            for (GsmFileName n : GsmCatalog.list(dir, null, null)) {
                if (!DEGREE.containsKey(n.product())) {
                    skipped.add(n.path().getFileName().toString());
                    continue;
                }
                String key = n.centre() + " " + n.product();
                try {
                    GsmFile f = GsmReader.read(n.path());
                    counts.merge(key + " " + n.release(), 1, Integer::sum);
                    tides.computeIfAbsent(n.centre(), k -> new TreeSet<>()).add(f.tideSystem().name());
                    radii.computeIfAbsent(n.centre(), k -> new TreeSet<>()).add(f.radius());
                    months.computeIfAbsent(key, k -> new TreeSet<>())
                            .add(YearMonth.from(DecimalYear.midpoint(f.start(), f.end())));
                    if (f.gm() != GM) {
                        errors.add(n.path() + ": GM = " + f.gm());
                    }
                    if (!RADII.contains(f.radius())) {
                        errors.add(n.path() + ": a = " + f.radius());
                    }
                    Integer expected = DEGREE.get(n.product());
                    if (expected != null && expected != f.maxDegree()) {
                        errors.add(n.path() + ": степінь " + f.maxDegree() + " для " + n.product());
                    }
                } catch (IOException e) {
                    errors.add(e.getMessage());
                }
            }
            for (String product : List.of("BA01", "BB01")) {
                overlaps.addAll(GsmCatalog.overlaps(GsmCatalog.list(dir, null, product)));
            }
        }
        System.out.println("Прочитано файлів GSM (центр, продукт, реліз): " + counts);
        System.out.println("Приливні системи: " + tides);
        System.out.println("Радіуси a: " + radii);
        for (Map.Entry<String, Set<YearMonth>> e : months.entrySet()) {
            TreeSet<YearMonth> have = new TreeSet<>(e.getValue());
            List<YearMonth> missing = new ArrayList<>();
            for (YearMonth m = have.first(); !m.isAfter(have.last()); m = m.plusMonths(1)) {
                if (!have.contains(m)) {
                    missing.add(m);
                }
            }
            System.out.printf("%s: %d міс. (%s — %s), пропущено %d%n", e.getKey(), have.size(), have.first(),
                    have.last(), missing.size());
        }
        System.out.println("Перекриття інтервалів: " + overlaps.size());
        System.out.println("Пропущено (продукти поза BA01/BB01): " + skipped);
        errors.forEach(System.out::println);
        assertTrue(errors.isEmpty(), "помилок: " + errors.size());
    }

    @Test
    void technicalNotesAreReadable() throws IOException {
        Path tn = RAW.resolve("TN");
        assumeTrue(Files.isDirectory(tn), "немає data/raw/grace/TN");
        Path latest;
        try (Stream<Path> s = Files.list(tn)) {
            latest = s.filter(Files::isDirectory).max(Path::compareTo).orElseThrow();
        }
        for (String centre : List.of("CSR", "JPL", "GFZ")) {
            List<DegreeOneRecord> r = Tn13Reader.read(latest.resolve("TN-13_GEOC_" + centre + "_RL06.3.txt"));
            assertTrue(r.size() > 200);
            System.out.printf("TN-13 %s: %d записів, %s — %s%n", centre, r.size(), r.get(0).start().toLocalDate(),
                    r.get(r.size() - 1).end().toLocalDate());
        }
        List<LowDegreeRecord> r = Tn14Reader.read(latest.resolve("TN-14_C30_C20_SLR_GSFC.txt"));
        long withC30 = r.stream().filter(x -> !Double.isNaN(x.c30())).count();
        System.out.printf("TN-14: %d записів, з C30: %d, %s — %s%n", r.size(), withC30,
                r.get(0).start().toLocalDate(), r.get(r.size() - 1).end().toLocalDate());
        assertTrue(r.size() > 200);
        // C30 відсутній лише до MJD 55987 (заголовок TN-14).
        assertEquals(0, r.stream().filter(x -> x.mjdStart() >= 55987.0 && Double.isNaN(x.c30())).count());
    }
}
