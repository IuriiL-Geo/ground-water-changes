package ua.geodesy.gracegw.corr;

import static ua.geodesy.gracegw.corr.CorrConstants.GRACE_C30_REPLACEMENT_START;
import static ua.geodesy.gracegw.corr.CorrConstants.MISSION_GRACE;
import static ua.geodesy.gracegw.corr.CorrConstants.MISSION_GRACE_FO;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Правило заміни C̄30 значенням TN-14: для GRACE — у місяцях, середина яких не раніше {@code graceFrom};
 * для GRACE-FO — завжди.
 *
 * @param graceFrom перший день, з якого замінюється C̄30 GRACE
 */
public record C30Policy(LocalDate graceFrom) {

    /** Рекомендація Loomis et al. (2020): GRACE з серпня 2016 р. і весь GRACE-FO. */
    public static C30Policy loomis2020() {
        return new C30Policy(GRACE_C30_REPLACEMENT_START);
    }

    /**
     * @param mission GRAC або GRFO
     * @param midpoint середина інтервалу осереднення
     */
    public boolean replace(String mission, LocalDateTime midpoint) {
        return switch (mission) {
            case MISSION_GRACE_FO -> true;
            case MISSION_GRACE -> !midpoint.isBefore(graceFrom.atStartOfDay());
            default -> throw new IllegalArgumentException("Невідома місія: " + mission);
        };
    }
}
