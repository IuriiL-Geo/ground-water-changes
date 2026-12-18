package ua.geodesy.gracegw;

/**
 * Фізичні константи проєкту, спільні для всіх пакетів (CLAUDE.md, «Конвенції фізичної геодезії»).
 * GM і a сюди не входять: їх беруть із заголовка кожного файлу GSM.
 */
public final class PhysicalConstants {

    private PhysicalConstants() {
    }

    /**
     * Густина прісної води ρw = 1000 кг/м³, якою маса на одиницю площі σ переводиться в еквівалентну
     * водну товщу h = σ/ρw (Wahr et al., 1998, J. Geophys. Res. 103(B12), рівн. 14 [перевірити]).
     * Та сама густина неявно стоїть у GLDAS (1 кг/м² = 1 мм) і в масконах JPL.
     */
    public static final double RHO_WATER = 1000.0;
}
