package ua.geodesy.gracegw.corr;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import ua.geodesy.gracegw.io.TextFiles;
import ua.geodesy.gracegw.sh.ShCoefficients;

/**
 * Модель GIA: лінійні тренди повністю нормованих коефіцієнтів Стокса, 1/рік, з GM і a моделі. Читається
 * формат GFZ GravIS SHM (заголовок YAML до рядка {@code # End of YAML header}, далі рядки
 * {@code GRDOTA n m C S}); так поширюється ICE-6G_D (VM5a) (Peltier et al., 2018), див.
 * {@code scripts/download/gia.sh}.
 *
 * @param rates тренди C̄nm, S̄nm
 * @param gm GM моделі, м³/с²
 * @param radius a моделі, м
 */
public record GiaModel(ShCoefficients rates, double gm, double radius) {

    private static final String END_OF_HEADER = "# End of YAML header";
    private static final String RECORD_KEY = "GRDOTA";

    public GiaModel {
        rates = rates.copy();
    }

    @Override
    public ShCoefficients rates() {
        return rates.copy();
    }

    public static GiaModel read(Path path) throws IOException {
        List<String> lines = TextFiles.readLines(path);
        String name = path.getFileName().toString();
        int end = lines.indexOf(END_OF_HEADER);
        if (end < 0) {
            throw new IllegalArgumentException(name + ": немає рядка «" + END_OF_HEADER + "»");
        }
        List<String> header = lines.subList(0, end);
        String norm = value(header, "normalization", name);
        if (!norm.toLowerCase(Locale.ROOT).equals("fully normalized")) {
            throw new IllegalArgumentException(name + ": нормування «" + norm + "», потрібне fully normalized");
        }
        double gm = Double.parseDouble(nestedValue(header, "earth_gravity_param", name));
        double a = Double.parseDouble(nestedValue(header, "mean_equator_radius", name));
        int nmax = 0;
        for (String l : lines.subList(end + 1, lines.size())) {
            String[] f = l.trim().split("\\s+");
            if (f.length == 5 && f[0].equals(RECORD_KEY)) {
                nmax = Math.max(nmax, Integer.parseInt(f[1]));
            }
        }
        ShCoefficients c = new ShCoefficients(nmax);
        for (String l : lines.subList(end + 1, lines.size())) {
            String[] f = l.trim().split("\\s+");
            if (f.length != 5 || !f[0].equals(RECORD_KEY)) {
                continue;
            }
            int n = Integer.parseInt(f[1]);
            int m = Integer.parseInt(f[2]);
            c.setC(n, m, TextFiles.parseNumber(f[3]));
            if (m > 0) {
                c.setS(n, m, TextFiles.parseNumber(f[4]));
            }
        }
        return new GiaModel(c, gm, a);
    }

    /**
     * Тренди до степеня {@code nmax}, перераховані до GM і a файлу GSM: той самий потенціал
     * V = (GM/r)·Σ(a/r)ⁿ·C̄nm·Ȳnm з іншими сталими дає C̄′ = C̄·(GM/GM′)·(a/a′)ⁿ
     * (Heiskanen &amp; Moritz, 1967, рівн. 1-89 [перевірити]). Для ICE-6G_D (a = 6378136,46 м) і GSM
     * (a = 6378136,3 м) множник для n = 96 становить 1 + 2,4·10⁻⁶.
     */
    public ShCoefficients ratesFor(double gsmGm, double gsmRadius, int nmax) {
        if (nmax > rates.maxDegree()) {
            throw new IllegalArgumentException("Модель GIA до степеня " + rates.maxDegree() + ", запитано " + nmax);
        }
        ShCoefficients out = new ShCoefficients(nmax);
        double q = gm / gsmGm;
        double ratio = radius / gsmRadius;
        for (int n = 0; n <= nmax; n++) {
            double s = q * Math.pow(ratio, n);
            for (int m = 0; m <= n; m++) {
                out.setC(n, m, rates.c(n, m) * s);
                if (m > 0) {
                    out.setS(n, m, rates.s(n, m) * s);
                }
            }
        }
        return out;
    }

    /** Значення «ключ : значення» з заголовка. */
    private static String value(List<String> header, String key, String name) {
        for (String l : header) {
            String t = l.trim();
            if (t.startsWith(key)) {
                int colon = t.indexOf(':');
                if (colon > 0 && t.substring(0, colon).trim().equals(key)) {
                    return t.substring(colon + 1).trim();
                }
            }
        }
        throw new IllegalArgumentException(name + ": у заголовку немає «" + key + "»");
    }

    /** Поле {@code value} блоку {@code key:} заголовка. */
    private static String nestedValue(List<String> header, String key, String name) {
        for (int i = 0; i < header.size(); i++) {
            String t = header.get(i).trim();
            if (t.startsWith(key) && t.substring(key.length()).trim().equals(":")) {
                for (int j = i + 1; j < header.size(); j++) {
                    String u = header.get(j).trim();
                    if (u.startsWith("value")) {
                        return u.substring(u.indexOf(':') + 1).trim();
                    }
                }
            }
        }
        throw new IllegalArgumentException(name + ": у заголовку немає «" + key + ".value»");
    }
}
