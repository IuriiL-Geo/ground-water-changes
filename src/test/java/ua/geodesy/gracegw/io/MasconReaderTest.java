package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.geodesy.gracegw.io.NetcdfGridReader.Region;
import ucar.ma2.Array;
import ucar.ma2.DataType;
import ucar.ma2.InvalidRangeException;
import ucar.nc2.Attribute;
import ucar.nc2.write.NetcdfFormatWriter;

class MasconReaderTest {

    @TempDir
    Path dir;

    private static final Region REGION = new Region(40, 60, 20, 40);
    private static final double CM = 12.0;

    /** Файл 2 × 2 клітинки по 10°, один місяць, усі значення CM см; densityNote — глобальний атрибут або null. */
    private Path file(String name, String attr, String densityNote) throws IOException, InvalidRangeException {
        Path p = dir.resolve(name);
        NetcdfFormatWriter.Builder b = NetcdfFormatWriter.createNewNetcdf3(p.toString());
        if (densityNote != null) {
            b.addAttribute(new Attribute(attr, densityNote));
        }
        b.addAttribute(new Attribute("postprocess_2", "RL06 AOD1B (GAD) ADDED BACK TO OCEAN PIXELS ONLY"));
        b.addDimension("lat", 2);
        b.addDimension("lon", 2);
        b.addDimension("time", 1);
        b.addVariable("lat", DataType.DOUBLE, "lat").addAttribute(new Attribute("units", "degrees_north"));
        b.addVariable("lon", DataType.DOUBLE, "lon").addAttribute(new Attribute("units", "degrees_east"));
        b.addVariable("time", DataType.DOUBLE, "time")
                .addAttribute(new Attribute("units", "days since 2002-01-01T00:00:00Z"));
        b.addVariable("lwe_thickness", DataType.DOUBLE, "time lat lon").addAttribute(new Attribute("units", "cm"));
        try (NetcdfFormatWriter w = b.build()) {
            w.write("lat", Array.makeFromJavaArray(new double[] {45, 55}));
            w.write("lon", Array.makeFromJavaArray(new double[] {25, 35}));
            w.write("time", Array.makeFromJavaArray(new double[] {745.5}));
            w.write("lwe_thickness", Array.makeFromJavaArray(new double[][][] {{{CM, CM}, {CM, CM}}}));
        }
        return p;
    }

    @Test
    void csrDensity1025IsRescaledTo1000() throws Exception {
        // Та сама маса σ = ρ·h: h(1000) = h(1025)·1025/1000.
        Path p = file("csr.nc", "postprocess_1",
                "Water density used to convert to equivalent water height: 1025 kg/m^3");
        GridSeries s = MasconReader.readEwh(p, REGION);
        assertEquals(10 * CM * 1.025, s.values()[0][1][1], 1e-12);
        assertEquals(1025.0, MasconReader.waterDensity(p), 0.0);
    }

    @Test
    void jplDensity1000IsUnchanged() throws Exception {
        Path p = file("jpl.nc", "postprocess_2x",
                "Water density used to convert to equivalent water height: 1000 kg/m^3");
        assertEquals(10 * CM, MasconReader.readEwh(p, REGION).values()[0][0][0], 1e-12);
    }

    @Test
    void missingDensityIsAnError() throws Exception {
        Path p = file("none.nc", "x", null);
        assertThrows(IOException.class, () -> MasconReader.readEwh(p, REGION));
    }

    @Test
    void conflictingDensitiesAreAnError() throws Exception {
        Path p = file("two.nc", "postprocess_1",
                "Water density used to convert to equivalent water height: 1025 kg/m^3; "
                + "Water density used to convert to equivalent water height: 1000 kg/m^3");
        assertThrows(IOException.class, () -> MasconReader.readEwh(p, REGION));
    }
}
