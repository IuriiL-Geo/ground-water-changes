package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TimeSeriesTextTest {

    @TempDir
    Path dir;

    private static TimeSeries sample() {
        return new TimeSeries("Середня TWSA по Україні", "CSR RL06.3, фільтр Гауса 300 км",
                List.of("twsa", "sigma"), List.of("mm", "mm"),
                new double[] {2004.042350, 2004.123288, 2004.204918},
                new double[][] {{12.3456, Double.NaN, -7.5}, {1.2, 1.3, 1.25}});
    }

    @Test
    void roundTrip() throws IOException {
        Path p = dir.resolve("a.txt");
        TimeSeries s = sample();
        TimeSeriesText.write(p, s);
        TimeSeries r = TimeSeriesText.read(p);
        assertEquals(s.title(), r.title());
        assertEquals(s.source(), r.source());
        assertEquals(s.names(), r.names());
        assertEquals(s.units(), r.units());
        assertArrayEquals(s.decimalYear(), r.decimalYear(), 5e-7);
        assertArrayEquals(new double[] {12.346, Double.NaN, -7.5}, r.column(0), 5e-4);
        assertArrayEquals(s.column(1), r.column(1), 5e-4);
    }

    @Test
    void dataLinesUseDotAndNaNWhateverTheLocale() throws IOException {
        Locale saved = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("uk-UA"));
            Path p = dir.resolve("b.txt");
            TimeSeriesText.write(p, sample());
            List<String> lines = Files.readAllLines(p, StandardCharsets.UTF_8);
            List<String> data = lines.stream().filter(l -> !l.startsWith("#")).toList();
            assertEquals(List.of(
                    "2004.042350 12.346 1.200",
                    "2004.123288 NaN 1.300",
                    "2004.204918 -7.500 1.250"), data);
            assertFalse(data.stream().anyMatch(l -> l.contains(",")));
            assertTrue(lines.contains("# columns: decimal_year twsa sigma"));
            assertTrue(lines.contains("# units: year mm mm"));
        } finally {
            Locale.setDefault(saved);
        }
    }

    @Test
    void readerIgnoresOtherCommentsAndBlankLines() throws IOException {
        Path p = dir.resolve("c.txt");
        Files.writeString(p, """
                # title: ряд
                # source: тест
                # columns: decimal_year a
                # units: year mm
                # довільний коментар
                2010.5 1.0

                2011.5\t2.0
                """, StandardCharsets.UTF_8);
        TimeSeries r = TimeSeriesText.read(p);
        assertArrayEquals(new double[] {2010.5, 2011.5}, r.decimalYear(), 0.0);
        assertArrayEquals(new double[] {1.0, 2.0}, r.column(0), 0.0);
    }

    @Test
    void wrongNumberOfFieldsIsAnError() throws IOException {
        Path p = dir.resolve("d.txt");
        Files.writeString(p, "# columns: decimal_year a b\n# units: year mm mm\n2010.5 1.0\n");
        assertThrows(IOException.class, () -> TimeSeriesText.read(p));
    }

    @Test
    void refusesToWriteIntoRawData() {
        Path p = dir.resolve("data/raw/x.txt");
        assertThrows(IllegalArgumentException.class, () -> TimeSeriesText.write(p, sample()));
    }

    @Test
    void inconsistentSeriesIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new TimeSeries("t", "s",
                List.of("a"), List.of("mm"), new double[] {2010, 2011}, new double[][] {{1}}));
        assertThrows(IllegalArgumentException.class, () -> new TimeSeries("t", "s",
                List.of("a b"), List.of("mm"), new double[] {2010}, new double[][] {{1}}));
        assertThrows(IllegalArgumentException.class, () -> new TimeSeries("t", "s",
                List.of("a"), List.of("mm", "mm"), new double[] {2010}, new double[][] {{1}}));
    }
}
