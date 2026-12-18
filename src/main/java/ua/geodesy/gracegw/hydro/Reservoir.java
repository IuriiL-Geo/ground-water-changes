package ua.geodesy.gracegw.hydro;

import java.time.LocalDate;

/**
 * Великі водосховища України, запаси яких віднімаються від GRACE (≥ 2 км³): Дніпровський каскад і
 * Дністровське.
 *
 * <p>Площа дзеркала й повний об'єм за НПР: Дніпровський каскад — Khilchevskyi et al. (2022),
 * Journal of Water and Land Development 52, 101–107, табл. 2; Дністровське — там само, розд.
 * «Results» (3,0 км³, 142 км²).
 *
 * <p>Ідентифікатори:
 * <ul>
 *   <li>DAHITI — віртуальний пост альтиметрії (перелік цілей API v2, data/raw/dahiti/targets.json);
 *       0 — для водосховища ряду немає;</li>
 *   <li>HydroLAKES (Hylak_id) — полігон дзеркала (Messager et al., 2016), що задає розподіл маси.</li>
 * </ul>
 *
 * <p>Менші водосховища (Печенізьке, Оскільське тощо) не враховано: їхні об'єми менші за 0,5 км³
 * (≤ 1 мм над Україною), а ряди DAHITI короткі.
 */
public enum Reservoir {
    /** Київське. DAHITI 2616 (51,03° пн. ш., 30,26° сх. д.), ряд із 2008 р. */
    KYIV("Київське", 2616, 1213, 922, 3.73),
    /** Канівське. DAHITI 13720 (50,35° пн. ш., 30,60° сх. д.), ряд із 2016 р. */
    KANIV("Канівське", 13720, 1223, 582, 2.50),
    /** Кременчуцьке. DAHITI 115 (49,30° пн. ш., 32,57° сх. д.), ряд із 1993 р. */
    KREMENCHUK("Кременчуцьке", 115, 125, 2252, 13.52),
    /** Кам'янське (колишнє Дніпродзержинське). Ряду DAHITI немає. */
    KAMIANSKE("Кам'янське", 0, 1233, 567, 2.46),
    /** Дніпровське. Ряду DAHITI немає. */
    DNIPRO("Дніпровське", 0, 1241, 410, 3.32),
    /**
     * Каховське. DAHITI 11364 (47,48° пн. ш., 34,07° сх. д.), ряд 2016-04 … 2023-06-04; спорожніло після
     * знищення греблі Каховської ГЕС російськими військами 6 червня 2023 р. (Tretyak et al., 2026).
     */
    KAKHOVKA("Каховське", 11364, 129, 2155, 18.18),
    /** Дністровське. DAHITI 21827 (48,54° пн. ш., 26,62° сх. д.), ряд із 2016 р. */
    DNIESTER("Дністровське", 21827, 13927, 142, 3.0);

    /**
     * День знищення греблі Каховської ГЕС (6 червня 2023 р., близько 02:50 за київським часом;
     * Tretyak et al., 2026).
     */
    public static final LocalDate KAKHOVKA_DAM_DESTRUCTION = LocalDate.of(2023, 6, 6);

    /**
     * НПР Каховського водосховища, м (Балтійська система) [перевірити]. Висоти DAHITI віднесено до
     * геоїда EGM2008; різницю систем (дециметри) не враховано, вона дає похибку ~0,2–0,5 км³ у повному
     * об'ємі перед подією.
     */
    public static final double KAKHOVKA_NPL_M = 16.0;

    /**
     * Залишковий об'єм Каховського після спорожнення, км³. Типово 0: за Yi et al. (2025, EGU25-15017)
     * за 30 діб водосховище «майже повністю спорожніло» (втрата 20,4 ± 1,4 км³). Чутливість — в HydroIT.
     */
    public static final double KAKHOVKA_RESIDUAL_KM3 = 0.0;

    private final String ukrainianName;
    private final long dahitiId;
    private final long hylakId;
    private final double areaKm2;
    private final double volumeKm3;

    Reservoir(String ukrainianName, long dahitiId, long hylakId, double areaKm2, double volumeKm3) {
        this.ukrainianName = ukrainianName;
        this.dahitiId = dahitiId;
        this.hylakId = hylakId;
        this.areaKm2 = areaKm2;
        this.volumeKm3 = volumeKm3;
    }

    public String ukrainianName() {
        return ukrainianName;
    }

    /** Ідентифікатор DAHITI; 0 — ряду немає. */
    public long dahitiId() {
        return dahitiId;
    }

    public boolean hasLevels() {
        return dahitiId != 0;
    }

    /** Hylak_id полігона HydroLAKES. */
    public long hylakId() {
        return hylakId;
    }

    /** Площа дзеркала за НПР, км². */
    public double areaKm2() {
        return areaKm2;
    }

    /** Повний об'єм за НПР, км³. */
    public double volumeKm3() {
        return volumeKm3;
    }

    /** Спорожнення (лише Каховське) з заданим залишковим об'ємом або {@code null}. */
    public ReservoirStorage.Drainage drainage(double residualKm3) {
        return this == KAKHOVKA
                ? new ReservoirStorage.Drainage(KAKHOVKA_DAM_DESTRUCTION, volumeKm3, KAKHOVKA_NPL_M, residualKm3)
                : null;
    }
}
