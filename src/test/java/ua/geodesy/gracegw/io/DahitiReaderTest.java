package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Читання рядів рівня води DAHITI (API v2, JSON) на синтетичних файлах. */
class DahitiReaderTest {

    @TempDir
    Path dir;

    private Path write(String text) throws IOException {
        Path p = dir.resolve("water_level_altimetry.json");
        Files.writeString(p, text, StandardCharsets.UTF_8);
        return p;
    }

    @Test
    void readsHeaderAndLevels() throws IOException {
        Path p = write("""
                {
                 "dahiti_id": 115,
                 "target_name": "Kremenchuk, Reservoir",
                 "location": null,
                 "longitude": 32.569,
                 "latitude": 49.2965,
                 "geoid": 23.5369,
                 "data": [
                  {"datetime": "1993-03-11 23:57:31", "wse": 79.421, "wse_u": 0.005},
                  {"datetime": "2026-11-09 09:31:32", "wse": 7.9303e1, "wse_u": 0.002, "extra": [1, {"a": true}]},
                  {"datetime": "2000-01-01 00:00:00", "wse": null, "wse_u": null}
                 ]
                }
                """);
        DahitiReader.WaterLevels w = DahitiReader.readWaterLevel(p);
        assertEquals(115L, w.id());
        assertEquals("Kremenchuk, Reservoir", w.name());
        assertEquals(32.569, w.longitude(), 0.0);
        assertEquals(49.2965, w.latitude(), 0.0);
        // Запис без рівня пропускається; порядок — за часом.
        assertEquals(2, w.levels().size());
        assertEquals(LocalDateTime.of(1993, 3, 11, 23, 57, 31), w.levels().get(0).time());
        assertEquals(79.421, w.levels().get(0).height(), 0.0);
        assertEquals(0.005, w.levels().get(0).sigma(), 0.0);
        assertEquals(79.303, w.levels().get(1).height(), 1e-12);
    }

    @Test
    void sortsByTimeAndDecodesEscapes() throws IOException {
        Path p = write("""
                {"dahiti_id": 7, "target_name": "Ostrovs\\u0060ke, \\"Lake\\"", "longitude": 23.7, "latitude": 51.5,
                 "data": [{"datetime": "2020-02-01 00:00:00", "wse": 2.0, "wse_u": 0.1},
                          {"datetime": "2020-01-01 00:00:00", "wse": -1.5, "wse_u": 0.1}]}
                """);
        DahitiReader.WaterLevels w = DahitiReader.readWaterLevel(p);
        assertEquals("Ostrovs`ke, \"Lake\"", w.name());
        assertEquals(-1.5, w.levels().get(0).height(), 0.0);
        assertEquals(2.0, w.levels().get(1).height(), 0.0);
    }

    @Test
    void rejectsMalformedFiles() throws IOException {
        // Повідомлення API про помилку замість даних, обірваний JSON і HTML-сторінка.
        Path noData = write("{\"code\": 403, \"message\": \"Permission denied\"}");
        assertThrows(IOException.class, () -> DahitiReader.readWaterLevel(noData));
        Path broken = write("{\"dahiti_id\": 1, \"data\": [{\"datetime\": \"2020-01-01 00:00:00\", \"wse\": 1.0");
        assertThrows(IOException.class, () -> DahitiReader.readWaterLevel(broken));
        Path html = write("<html><body>Error</body></html>");
        assertThrows(IOException.class, () -> DahitiReader.readWaterLevel(html));
        Path badDate = write("{\"dahiti_id\": 1, \"target_name\": \"x\", \"longitude\": 0, \"latitude\": 0,"
                + " \"data\": [{\"datetime\": \"2020/01/01\", \"wse\": 1.0, \"wse_u\": 0.1}]}");
        assertThrows(IOException.class, () -> DahitiReader.readWaterLevel(badDate));
    }
}
