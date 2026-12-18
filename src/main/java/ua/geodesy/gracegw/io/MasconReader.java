package ua.geodesy.gracegw.io;

import static ua.geodesy.gracegw.PhysicalConstants.RHO_WATER;
import static ua.geodesy.gracegw.io.IoConstants.MASCON_DENSITY_PATTERN;
import static ua.geodesy.gracegw.io.IoConstants.MASCON_EWH_VARIABLE;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Matcher;
import ua.geodesy.gracegw.io.NetcdfGridReader.Region;
import ucar.nc2.Attribute;
import ucar.nc2.NetcdfFile;
import ucar.nc2.NetcdfFiles;

/**
 * Читання масконних розв'язків (JPL, CSR) з приведенням до спільної густини води ρw = 1000 кг/м³.
 *
 * <p>Маскони оцінюють масу на одиницю площі σ; еквівалентна водна товща h = σ/ρ залежить від того,
 * яку густину ρ взяв центр. JPL RL06.3Mv04 бере 1000 кг/м³, CSR RL06.3 — 1025 кг/м³ (морська вода)
 * для всіх клітинок. Перерахунок h₁₀₀₀ = h_ρ · ρ/ρw зберігає масу і робить маскони порівнянними між
 * собою, із власним синтезом (Wahr et al., 1998) і з GLDAS. Густину, як GM і a для GSM, беремо із
 * заголовка файлу (глобальний атрибут «Water density used to convert to equivalent water height: … kg/m^3»),
 * а не задаємо в коді.
 */
public final class MasconReader {

    private MasconReader() {
    }

    /** Еквівалентна водна товща {@code lwe_thickness} у мм при ρw = 1000 кг/м³. */
    public static GridSeries readEwh(Path file, Region region) throws IOException {
        double rho = waterDensity(file);
        GridSeries s = NetcdfGridReader.readEwh(file, MASCON_EWH_VARIABLE, region);
        double f = rho / RHO_WATER;
        if (f == 1.0) {
            return s;
        }
        for (double[][] layer : s.values()) {
            for (double[] row : layer) {
                for (int j = 0; j < row.length; j++) {
                    row[j] *= f;
                }
            }
        }
        return new GridSeries(s.name(), s.units(), s.longName() + String.format(Locale.ROOT,
                " (перераховано з ρ = %.0f до %.0f кг/м³)", rho, RHO_WATER), s.grid(), s.time(), s.start(),
                s.end(), s.values());
    }

    /**
     * Густина води, якою центр перевів масу в EWH, кг/м³, — з глобальних атрибутів файлу.
     *
     * @throws IOException якщо атрибута немає або в ньому кілька різних значень
     */
    public static double waterDensity(Path file) throws IOException {
        TreeSet<Double> found = new TreeSet<>();
        try (NetcdfFile nc = NetcdfFiles.open(file.toString())) {
            for (Attribute a : nc.getRootGroup().attributes()) {
                if (!a.isString()) {
                    continue;
                }
                Matcher m = MASCON_DENSITY_PATTERN.matcher(a.getStringValue());
                while (m.find()) {
                    found.add(Double.parseDouble(m.group(1)));
                }
            }
        }
        if (found.size() != 1) {
            throw new IOException(file + ": у глобальних атрибутах " + (found.isEmpty() ? "немає густини води"
                    : "кілька різних густин води " + found) + " («Water density used to convert …»)");
        }
        return found.first();
    }
}
