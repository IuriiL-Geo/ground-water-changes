package ua.geodesy.gracegw.io;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Перелік файлів Level-2 (GSM, GAC) у каталозі за назвами (без читання вмісту). */
public final class GsmCatalog {

    private GsmCatalog() {
    }

    /**
     * Файли GSM каталогу (без підкаталогів), відсортовані за першим днем, потім за назвою.
     *
     * @param dir каталог
     * @param centre код центру (UTCSR, JPLEM, GFZOP) або null — будь-який
     * @param product код продукту (BA01, BB01) або null — будь-який
     */
    public static List<GsmFileName> list(Path dir, String centre, String product) throws IOException {
        return list(dir, GsmFileName.Kind.GSM, centre, product);
    }

    /**
     * Файли продукту {@code kind} каталогу (без підкаталогів), відсортовані за першим днем, потім за назвою.
     *
     * @param dir каталог
     * @param kind тип продукту (GSM, GAC)
     * @param centre код центру або null — будь-який
     * @param product код продукту (BA01, BB01, BC01) або null — будь-який
     */
    public static List<GsmFileName> list(Path dir, GsmFileName.Kind kind, String centre, String product)
            throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(Files::isRegularFile)
                    .filter(p -> GsmFileName.matches(p, kind))
                    .map(p -> GsmFileName.parse(p, kind))
                    .filter(n -> centre == null || centre.equals(n.centre()))
                    .filter(n -> product == null || product.equals(n.product()))
                    .sorted(Comparator.comparing(GsmFileName::start)
                            .thenComparing(n -> n.path().getFileName().toString()))
                    .toList();
        }
    }

    /**
     * Описи пар сусідніх (за початком) файлів, інтервали яких перекриваються. Список має бути
     * відсортований, як повертає {@link #list}. Перекриття трапляються в окремих місяцях GRACE і
     * GRACE-FO; що з ними робити, вирішує етап підготовки рядів, а не {@code io}.
     */
    public static List<String> overlaps(List<GsmFileName> sorted) {
        List<String> out = new ArrayList<>();
        for (int i = 1; i < sorted.size(); i++) {
            GsmFileName a = sorted.get(i - 1);
            GsmFileName b = sorted.get(i);
            if (!b.start().isAfter(a.endInclusive())) {
                out.add(a.path().getFileName() + " і " + b.path().getFileName());
            }
        }
        return out;
    }
}
