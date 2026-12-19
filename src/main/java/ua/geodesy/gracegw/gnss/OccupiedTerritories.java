package ua.geodesy.gracegw.gnss;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Дані станцій на тимчасово окупованих Російською Федерацією територіях України. Ці території українські, і
 * станції входять до групи «Україна». Дані з міжнародних мереж від українських чи міжнародних операторів
 * ({@link GnssConstants#INTERNATIONAL_SOURCE}) використовуються повністю. Для станцій з непідтвердженим
 * джерелом беруться лише спостереження до початку окупації, бо пізніші можуть надходити від установ РФ
 * (рішення 19.12.2026, docs/decisions.md). Таблиці областей і станцій — у {@link GnssConstants}.
 */
public final class OccupiedTerritories {

    private OccupiedTerritories() {
    }

    /**
     * Дата, з якої дані станції не використовуються (виключно), або порожньо, якщо обмеження немає.
     *
     * @param site      код станції
     * @param iso3166_2 код області Natural Earth admin-1, що містить станцію (null — поза областями)
     * @throws IllegalStateException якщо станція в частково окупованій області і рішення щодо неї немає
     */
    public static Optional<LocalDate> dataUntil(String site, String iso3166_2) {
        if (iso3166_2 == null || GnssConstants.INTERNATIONAL_SOURCE.containsKey(site)) {
            return Optional.empty();
        }
        if (GnssConstants.OCCUPIED_2014_OBLASTS.contains(iso3166_2)) {
            return Optional.of(GnssConstants.OCCUPATION_2014);
        }
        if (GnssConstants.PARTLY_OCCUPIED_OBLASTS.contains(iso3166_2)) {
            if (GnssConstants.OCCUPIED_STATIONS.containsKey(site)) {
                return Optional.of(GnssConstants.OCCUPIED_STATIONS.get(site));
            }
            if (GnssConstants.NOT_OCCUPIED_STATIONS.contains(site)) {
                return Optional.empty();
            }
            throw new IllegalStateException("Станція " + site + " у частково окупованій області " + iso3166_2
                    + ": додайте рішення в GnssConstants.OCCUPIED_STATIONS або NOT_OCCUPIED_STATIONS");
        }
        return Optional.empty();
    }
}
