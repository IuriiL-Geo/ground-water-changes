package ua.geodesy.gracegw.corr;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import ua.geodesy.gracegw.corr.MonthlySelection.OverlapPolicy;
import ua.geodesy.gracegw.io.GsmCatalog;
import ua.geodesy.gracegw.io.GsmFile;
import ua.geodesy.gracegw.io.GsmFileName;
import ua.geodesy.gracegw.io.GsmReader;
import ua.geodesy.gracegw.io.LowDegreeRecord;
import ua.geodesy.gracegw.io.Tn13Reader;
import ua.geodesy.gracegw.io.Tn14Reader;

/**
 * Ряди аномалій з усіма поправками {@code corr} для файлів GSM BA01 трьох центрів з {@code data/raw}
 * (спільне для перевірок на реальних даних: CorrIT, FilterIT). Без даних тест пропускається.
 */
public final class RawCorrectedSeries {

    /** Корінь сирих даних. */
    public static final Path RAW = Path.of("data/raw");

    /** Опорний період аномалій. */
    public static final ReferencePeriod REF = new ReferencePeriod(2004.0, 2009.999);

    /** Центр обробки: назва каталогу і позначка в імені файлу. */
    public static final String[][] CENTRES = {{"CSR", "UTCSR"}, {"JPL", "JPLEM"}, {"GFZ", "GFZOP"}};

    private RawCorrectedSeries() {
    }

    /** Найновіший (за іменем) файл у каталозі, що відповідає шаблону. */
    public static Optional<Path> latest(Path dir, String glob) throws IOException {
        if (!Files.isDirectory(dir)) {
            return Optional.empty();
        }
        var m = dir.getFileSystem().getPathMatcher("glob:" + glob);
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(p -> m.matches(p.getFileName())).max(Comparator.naturalOrder());
        }
    }

    /** Модель GIA ICE-6G_D з {@code data/raw/gia}. */
    public static GiaModel gia() throws IOException {
        Optional<Path> giaFile = latest(RAW.resolve("gia"), "*ICE-6G_D*");
        assumeTrue(giaFile.isPresent(), "немає моделі GIA");
        return GiaModel.read(giaFile.get());
    }

    /** Ряди CSR, JPL, GFZ (у цьому порядку) з усіма поправками. */
    public static Map<String, CorrectedSeries.Series> build(GiaModel gia) throws IOException {
        Optional<Path> tn14 = latest(RAW.resolve("grace/TN"), "TN-14_*.txt");
        assumeTrue(tn14.isPresent(), "немає TN-14");
        List<LowDegreeRecord> r14 = Tn14Reader.read(tn14.get());
        Map<String, CorrectedSeries.Series> out = new LinkedHashMap<>();
        for (String[] c : CENTRES) {
            Path tn13 = latest(RAW.resolve("grace/TN"), "TN-13_GEOC_" + c[0] + "_RL06.3.txt").orElseThrow();
            List<GsmFile> files = new ArrayList<>();
            for (String rel : List.of("RL06", "RL06.3")) {
                Path dir = RAW.resolve("grace/L2").resolve(c[0]).resolve(rel);
                assumeTrue(Files.isDirectory(dir), "немає " + dir);
                for (GsmFileName n : GsmCatalog.list(dir, c[1], "BA01")) {
                    files.add(GsmReader.read(n.path()));
                }
            }
            var ldr = new LowDegreeReplacement(r14, Tn13Reader.read(tn13), C30Policy.loomis2020());
            out.put(c[0], CorrectedSeries.build(files, ldr, gia, REF, OverlapPolicy.LARGEST_OVERLAP));
        }
        return out;
    }

    /** Множники EWH (мм) для набору чисел Лява в системі CF. */
    public static double[] ewhWeights(LoveNumbers.Set set, double radius, int nmax) throws IOException {
        LoveNumbers ln = LoveNumbers.read(set, LoveNumbersIT.file(set), nmax).inFrame(LoveNumbers.Frame.CF);
        return LoadFactors.ewhMillimetres(ln, radius);
    }
}
