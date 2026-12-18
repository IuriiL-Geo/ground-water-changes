package ua.geodesy.gracegw.corr;

import static ua.geodesy.gracegw.corr.CorrConstants.FRAME_CF_DIVISOR;
import static ua.geodesy.gracegw.corr.CorrConstants.FRAME_CF_L_WEIGHT;
import static ua.geodesy.gracegw.corr.CorrConstants.FRAME_CM_ALPHA;
import static ua.geodesy.gracegw.corr.CorrConstants.LOVE_CE_K1_TOLERANCE;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import ua.geodesy.gracegw.io.TextFiles;

/**
 * Числа Лява навантаження h′ₙ, k′ₙ і Шіди l′ₙ для n = 0…N з одного джерела (CLAUDE.md: k′ₙ і h′ₙ — з одного
 * джерела). Усі три набори — для моделі PREM; набір — параметр обробки, щоб порівняти вплив джерела.
 *
 * <p>Значення зберігаються в системі центра мас твердої Землі (CE), у якій подано всі три таблиці
 * (k′1 = 0). Степінь 1 залежить від системи відліку: h′1, k′1, l′1 зменшуються на α, де α = 0 для CE,
 * α = 1 для CM і α = (h′1 + 2l′1)/3 для CF (Blewitt, 2003, J. Geophys. Res. 108(B2), 2103, рівн. [перевірити]).
 * Для CF значення CE з самих h′1, l′1 у CF не відновлюються (там h′1 + 2l′1 = 0), тому зберігаємо CE, а
 * систему застосовуємо в методах доступу.
 */
public final class LoveNumbers {

    /** Джерело таблиці. */
    public enum Set {
        /** Wang et al. (2012), Computers &amp; Geosciences 49, 190–199; файл {@code PREM-LLNs-truncated.dat}. */
        WANG2012,
        /** Han &amp; Wahr (1995), Geophys. J. Int. 120, 287–311; файл {@code love_numbers} (gravity-toolkit). */
        HAN_WAHR1995,
        /** LoadDef, Martens et al. (2019), Earth Space Sci. 6; файл {@code lln_PREM.txt}, обчислений нами. */
        LOADDEF2019
    }

    /** Система відліку степеня 1. */
    public enum Frame {
        /** Центр мас твердої Землі. */
        CE,
        /** Центр мас системи Земля + поверхневе навантаження. */
        CM,
        /** Центр фігури поверхні Землі — типова для задач на суходолі. */
        CF
    }

    private final Set set;
    private final Frame frame;
    private final double[] hCe;
    private final double[] kCe;
    private final double[] lCe;

    /**
     * @param set джерело
     * @param frame система, у якій видаватимуться значення степеня 1
     * @param hCe h′ₙ у системі CE, n = 0…N
     * @param kCe k′ₙ у CE (k′0 = 0, k′1 = 0)
     * @param lCe l′ₙ у CE
     */
    public LoveNumbers(Set set, Frame frame, double[] hCe, double[] kCe, double[] lCe) {
        if (hCe.length != kCe.length || lCe.length != kCe.length || kCe.length < 2) {
            throw new IllegalArgumentException("Масиви h, k, l мають бути однакової довжини, не менше 2");
        }
        if (kCe[0] != 0.0) {
            throw new IllegalArgumentException("k′0 має дорівнювати 0, а дорівнює " + kCe[0]);
        }
        if (Math.abs(kCe[1]) > LOVE_CE_K1_TOLERANCE) {
            throw new IllegalArgumentException("Таблиця не в системі CE: k′1 = " + kCe[1] + " ≠ 0");
        }
        this.set = set;
        this.frame = frame;
        this.hCe = hCe.clone();
        this.kCe = kCe.clone();
        this.lCe = lCe.clone();
    }

    /**
     * Читання таблиці до степеня {@code nmax} (у системі CE).
     *
     * @throws IllegalArgumentException якщо в таблиці бракує степенів 1…nmax або вона не в системі CE
     */
    public static LoveNumbers read(Set set, Path path, int nmax) throws IOException {
        if (nmax < 1) {
            throw new IllegalArgumentException("nmax має бути ≥ 1: " + nmax);
        }
        double[] h = new double[nmax + 1];
        double[] k = new double[nmax + 1];
        double[] l = new double[nmax + 1];
        Arrays.fill(h, Double.NaN);
        Arrays.fill(k, Double.NaN);
        Arrays.fill(l, Double.NaN);
        List<String> lines = TextFiles.readLines(path);
        for (String line : lines) {
            String[] f = line.trim().split("\\s+");
            if (f.length < columns(set) || !f[0].matches("\\d+")) {
                continue;
            }
            int n = Integer.parseInt(f[0]);
            if (n > nmax) {
                continue;
            }
            switch (set) {
                // Han & Wahr: n, h, k, l (показник Фортрану D).
                case HAN_WAHR1995 -> {
                    h[n] = TextFiles.parseNumber(f[1]);
                    k[n] = TextFiles.parseNumber(f[2]);
                    l[n] = TextFiles.parseNumber(f[3]);
                }
                // Wang et al.: n, h, l, k, n·l, n·k.
                case WANG2012 -> {
                    h[n] = TextFiles.parseNumber(f[1]);
                    l[n] = TextFiles.parseNumber(f[2]);
                    k[n] = TextFiles.parseNumber(f[3]);
                }
                // LoadDef: n, h, n·l, n·k, далі асимптотичні значення.
                case LOADDEF2019 -> {
                    h[n] = TextFiles.parseNumber(f[1]);
                    l[n] = n == 0 ? 0.0 : TextFiles.parseNumber(f[2]) / n;
                    k[n] = n == 0 ? 0.0 : TextFiles.parseNumber(f[3]) / n;
                }
                default -> throw new IllegalStateException(set.toString());
            }
        }
        // Степінь 0: k′0 = l′0 = 0 за означенням (зміна маси не змінює потенціал поза Землею, а
        // горизонтальних зміщень немає); h′0 залишаємо NaN, якщо таблиця його не подає (Wang et al.).
        if (Double.isNaN(k[0])) {
            k[0] = 0.0;
            l[0] = 0.0;
        }
        for (int n = 1; n <= nmax; n++) {
            if (Double.isNaN(h[n]) || Double.isNaN(k[n]) || Double.isNaN(l[n])) {
                throw new IllegalArgumentException(path.getFileName() + ": немає степеня " + n
                        + " (запитано nmax = " + nmax + ")");
            }
        }
        return new LoveNumbers(set, Frame.CE, h, k, l);
    }

    /** Мінімальна кількість стовпців рядка даних. */
    private static int columns(Set set) {
        return switch (set) {
            case HAN_WAHR1995 -> 4;
            case WANG2012 -> 6;
            case LOADDEF2019 -> 4;
        };
    }

    /** Ті самі числа в іншій системі відліку степеня 1. */
    public LoveNumbers inFrame(Frame target) {
        return new LoveNumbers(set, target, hCe, kCe, lCe);
    }

    /** Зсув степеня 1 для поточної системи. */
    private double alpha() {
        return switch (frame) {
            case CE -> 0.0;
            case CM -> FRAME_CM_ALPHA;
            case CF -> (hCe[1] + FRAME_CF_L_WEIGHT * lCe[1]) / FRAME_CF_DIVISOR;
        };
    }

    private double shift(int n) {
        return n == 1 ? alpha() : 0.0;
    }

    public double h(int n) {
        return hCe[n] - shift(n);
    }

    public double k(int n) {
        return kCe[n] - shift(n);
    }

    public double l(int n) {
        return lCe[n] - shift(n);
    }

    public int maxDegree() {
        return kCe.length - 1;
    }

    public Set set() {
        return set;
    }

    public Frame frame() {
        return frame;
    }

    @Override
    public String toString() {
        return set + " (" + frame + ", n ≤ " + maxDegree() + ")";
    }
}
