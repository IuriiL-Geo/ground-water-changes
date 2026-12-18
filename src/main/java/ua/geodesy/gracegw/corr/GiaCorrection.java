package ua.geodesy.gracegw.corr;

import ua.geodesy.gracegw.sh.ShCoefficients;

/**
 * Вилучення лінійного тренду GIA: C̄nm(t) − Ċnm·(t − t₀), так само для S̄nm. Поправку застосовуємо до
 * віднімання середнього поля: тоді її внесок у середнє за опорний період вилучається разом із ним, і
 * результат не залежить від вибору t₀.
 */
public final class GiaCorrection {

    private GiaCorrection() {
    }

    /**
     * @param x коефіцієнти місяця
     * @param rate тренд GIA, 1/рік, того самого степеня і з тими самими GM, a ({@link GiaModel#ratesFor})
     * @param year середина інтервалу, десятковий рік
     * @param epoch епоха t₀, десятковий рік
     */
    public static ShCoefficients remove(ShCoefficients x, ShCoefficients rate, double year, double epoch) {
        return MeanField.subtract(x, rate, year - epoch);
    }
}
