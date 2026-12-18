package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Читання полігонів ESRI Shapefile (.shp) і атрибутів dBASE (.dbf) на синтетичних файлах. */
class ShapefileReaderTest {

    @TempDir
    Path dir;

    /** Частина полігона: пари (x, y). */
    private record Part(double[] xy) {
    }

    /** Синтетичний .shp з полігонами (тип 5); порожній список частин — нульовий запис (тип 0). */
    static void writeShp(Path shp, List<List<Part>> shapes, int fileCode) throws IOException {
        List<byte[]> contents = new ArrayList<>();
        for (List<Part> parts : shapes) {
            if (parts.isEmpty()) {
                ByteBuffer b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
                b.putInt(0);
                contents.add(b.array());
                continue;
            }
            int npts = parts.stream().mapToInt(p -> p.xy().length / 2).sum();
            ByteBuffer b = ByteBuffer.allocate(44 + 4 * parts.size() + 16 * npts).order(ByteOrder.LITTLE_ENDIAN);
            b.putInt(5);
            double xmin = Double.POSITIVE_INFINITY;
            double ymin = Double.POSITIVE_INFINITY;
            double xmax = Double.NEGATIVE_INFINITY;
            double ymax = Double.NEGATIVE_INFINITY;
            for (Part p : parts) {
                for (int i = 0; i < p.xy().length; i += 2) {
                    xmin = Math.min(xmin, p.xy()[i]);
                    xmax = Math.max(xmax, p.xy()[i]);
                    ymin = Math.min(ymin, p.xy()[i + 1]);
                    ymax = Math.max(ymax, p.xy()[i + 1]);
                }
            }
            b.putDouble(xmin).putDouble(ymin).putDouble(xmax).putDouble(ymax);   // рамка запису
            b.putInt(parts.size()).putInt(npts);
            int start = 0;
            for (Part p : parts) {
                b.putInt(start);
                start += p.xy().length / 2;
            }
            for (Part p : parts) {
                for (double v : p.xy()) {
                    b.putDouble(v);
                }
            }
            contents.add(b.array());
        }
        int total = 100 + contents.stream().mapToInt(c -> 8 + c.length).sum();
        ByteBuffer b = ByteBuffer.allocate(total);
        b.order(ByteOrder.BIG_ENDIAN).putInt(fileCode);
        b.position(24);
        b.putInt(total / 2);
        b.order(ByteOrder.LITTLE_ENDIAN).putInt(1000).putInt(5);
        b.position(100);
        int number = 1;
        // Індекс .shx: той самий заголовок і для кожного запису — зміщення та довжина вмісту в 16-бітних словах.
        ByteBuffer x = ByteBuffer.allocate(100 + 8 * contents.size());
        x.put(b.array(), 0, 100);
        x.order(ByteOrder.BIG_ENDIAN).putInt(24, x.capacity() / 2);
        x.position(100);
        for (byte[] c : contents) {
            x.order(ByteOrder.BIG_ENDIAN).putInt(b.position() / 2).putInt(c.length / 2);
            b.order(ByteOrder.BIG_ENDIAN).putInt(number++).putInt(c.length / 2);
            b.put(c);
        }
        Files.write(shp, b.array());
        String name = shp.getFileName().toString();
        Files.write(shp.resolveSibling(name.substring(0, name.lastIndexOf('.')) + ".shx"), x.array());
    }

    /** Поле dBASE: ім'я, тип (C або N), довжина, кількість знаків після коми. */
    private record Field(String name, char type, int length, int decimals) {
    }

    /** Синтетичний .dbf (dBASE III) з текстовими значеннями полів. */
    static void writeDbf(Path dbf, List<Field> fields, List<List<String>> rows) throws IOException {
        int recLen = 1 + fields.stream().mapToInt(Field::length).sum();
        int headLen = 32 + 32 * fields.size() + 1;
        ByteBuffer b = ByteBuffer.allocate(headLen + recLen * rows.size() + 1).order(ByteOrder.LITTLE_ENDIAN);
        b.put((byte) 3).put((byte) 126).put((byte) 12).put((byte) 18);
        b.putInt(rows.size()).putShort((short) headLen).putShort((short) recLen);
        b.position(32);
        for (Field f : fields) {
            byte[] name = new byte[11];
            byte[] n = f.name().getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(n, 0, name, 0, n.length);
            b.put(name).put((byte) f.type());
            b.putInt(0);
            b.put((byte) f.length()).put((byte) f.decimals());
            b.put(new byte[14]);
        }
        b.put((byte) 0x0D);
        for (List<String> row : rows) {
            b.put((byte) ' ');
            for (int k = 0; k < fields.size(); k++) {
                Field f = fields.get(k);
                String v = row.get(k);
                // Доповнення пробілами до довжини поля в байтах (кирилиця в UTF-8 — 2 байти на літеру).
                byte[] vb = v.getBytes(StandardCharsets.UTF_8);
                byte[] cell = new byte[f.length()];
                java.util.Arrays.fill(cell, f.type() == 'C' ? (byte) 0 : (byte) ' ');   // текст — нульові байти, як у Natural Earth
                System.arraycopy(vb, 0, cell, f.type() == 'C' ? 0 : f.length() - vb.length, vb.length);
                b.put(cell);
            }
        }
        b.put((byte) 0x1A);
        Files.write(dbf, b.array());
    }

    private static final List<Field> FIELDS = List.of(new Field("NAME", 'C', 16, 0),
            new Field("HYBAS_ID", 'N', 11, 0), new Field("AREA", 'N', 10, 2));

    /** Квадрат 0…10 з отвором 4…6 (дві частини) і трикутник; третій запис — нульовий. */
    private Path sample() throws IOException {
        Part outer = new Part(new double[] {0, 0, 0, 10, 10, 10, 10, 0, 0, 0});
        Part hole = new Part(new double[] {4, 4, 6, 4, 6, 6, 4, 6, 4, 4});
        Part tri = new Part(new double[] {20, 0, 25, 5, 30, 0, 20, 0});
        Path shp = dir.resolve("s.shp");
        writeShp(shp, List.of(List.of(outer, hole), List.of(tri), List.of()), 9994);
        writeDbf(dir.resolve("s.dbf"), FIELDS, List.of(List.of("Квадрат", "2080012345", "96.00"),
                List.of("Triangle", "2080000001", "25.50"), List.of("", "0", "0")));
        return shp;
    }

    @Test
    void readsPolygonPartsAndAttributes() throws IOException {
        List<ShapefileReader.ShapeRecord> shapes = ShapefileReader.read(sample());
        assertEquals(3, shapes.size());

        ShapefileReader.ShapeRecord sq = shapes.get(0);
        assertEquals(1, sq.number());
        assertEquals(2, sq.parts().size());
        assertArrayEquals(new double[] {0, 0, 10, 10, 0}, sq.parts().get(0)[0]);
        assertArrayEquals(new double[] {0, 10, 10, 0, 0}, sq.parts().get(0)[1]);
        assertArrayEquals(new double[] {4, 6, 6, 4, 4}, sq.parts().get(1)[0]);
        assertEquals("Квадрат", sq.attributes().get("NAME"));
        assertEquals(2080012345L, sq.attributes().get("HYBAS_ID"));
        assertEquals(96.0, (Double) sq.attributes().get("AREA"), 0.0);

        ShapefileReader.ShapeRecord tri = shapes.get(1);
        assertEquals(1, tri.parts().size());
        assertArrayEquals(new double[] {0, 5, 0, 0}, tri.parts().get(0)[1]);
        assertEquals(25.5, (Double) tri.attributes().get("AREA"), 0.0);
        assertEquals("Triangle", tri.attributes().get("NAME"));

        assertTrue(shapes.get(2).parts().isEmpty(), "нульовий запис — без частин");
        assertEquals("", shapes.get(2).attributes().get("NAME"));
    }

    @Test
    void rejectsWrongFileCode() throws IOException {
        Path shp = dir.resolve("bad.shp");
        writeShp(shp, List.of(List.of(new Part(new double[] {0, 0, 1, 0, 1, 1, 0, 0}))), 1234);
        writeDbf(dir.resolve("bad.dbf"), FIELDS, List.of(List.of("x", "1", "1")));
        assertThrows(IOException.class, () -> ShapefileReader.read(shp));
    }

    @Test
    void requiresDbfWithSameRecordCount() throws IOException {
        Path shp = sample();
        Files.delete(dir.resolve("s.dbf"));
        assertThrows(IOException.class, () -> ShapefileReader.read(shp));
        writeDbf(dir.resolve("s.dbf"), FIELDS, List.of(List.of("x", "1", "1")));
        assertThrows(IOException.class, () -> ShapefileReader.read(shp));
    }

    @Test
    void boundingBoxSelectsRecordsWithOriginalNumbers() throws IOException {
        Path shp = sample();
        List<ShapefileReader.ShapeRecord> all = ShapefileReader.read(shp);
        // Рамка 18…40 × −1…3 перетинає лише трикутник (20…30 × 0…5); нульовий запис не повертається.
        List<ShapefileReader.ShapeRecord> sel = ShapefileReader.read(shp, 18, -1, 40, 3);
        assertEquals(1, sel.size());
        assertEquals(2, sel.get(0).number());
        assertEquals("Triangle", sel.get(0).attributes().get("NAME"));
        assertArrayEquals(all.get(1).parts().get(0)[0], sel.get(0).parts().get(0)[0]);
        // Рамка, що охоплює все, дає обидва полігони; рамка поза ними — нічого.
        assertEquals(2, ShapefileReader.read(shp, -100, -100, 100, 100).size());
        assertTrue(ShapefileReader.read(shp, 50, 50, 60, 60).isEmpty());
    }

    @Test
    void findsPolygonsContainingPointsThroughIndex() throws IOException {
        Path shp = sample();
        // (2, 2) — у квадраті; (5, 5) — в отворі квадрата; (25, 2) — у трикутнику; (50, 50) — ніде.
        List<List<ShapefileReader.ShapeRecord>> hit = ShapefileReader.readContaining(shp,
                new double[][] {{2, 2}, {5, 5}, {25, 2}, {50, 50}, {29, 0.5}});
        assertEquals(5, hit.size());
        assertEquals(1, hit.get(0).size());
        assertEquals(1, hit.get(0).get(0).number());
        assertEquals("Квадрат", hit.get(0).get(0).attributes().get("NAME"));
        assertTrue(hit.get(1).isEmpty(), "точка в отворі не належить полігону");
        assertEquals(2080000001L, hit.get(2).get(0).attributes().get("HYBAS_ID"));
        assertTrue(hit.get(3).isEmpty());
        assertEquals(2, hit.get(4).get(0).number(), "точка біля краю трикутника, усередині");
        // Частини збігаються з повним читанням.
        assertArrayEquals(ShapefileReader.read(shp).get(1).parts().get(0)[0], hit.get(2).get(0).parts().get(0)[0]);
    }

    @Test
    void pointSearchRequiresConsistentIndex() throws IOException {
        Path shp = sample();
        Files.delete(dir.resolve("s.shx"));
        assertThrows(IOException.class, () -> ShapefileReader.readContaining(shp, new double[][] {{2, 2}}));
        // Індекс від іншого файлу (один запис замість трьох) — помилка, а не мовчазно неповний пошук.
        Path other = dir.resolve("o.shp");
        writeShp(other, List.of(List.of(new Part(new double[] {0, 0, 1, 0, 1, 1, 0, 0}))), 9994);
        Files.copy(dir.resolve("o.shx"), dir.resolve("s.shx"));
        assertThrows(IOException.class, () -> ShapefileReader.readContaining(shp, new double[][] {{2, 2}}));
    }
}
