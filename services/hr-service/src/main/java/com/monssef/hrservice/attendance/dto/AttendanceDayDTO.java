package com.monssef.hrservice.attendance.dto;

import com.monssef.hrservice.attendance.AttendanceStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

@Schema(description = "Journée de pointage d'un employé")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttendanceDayDTO {

    @Schema(description = "Jour (heure de Casablanca)", example = "2026-12-08")
    private LocalDate date;

    @Schema(description = "PRESENT ou LATE si l'employé a pointé, sinon ABSENT (jour ouvré passé) ou ON_LEAVE "
            + "(congé approuvé)")
    private AttendanceStatus status;

    @Schema(description = "Heure d'arrivée, absente sans pointage", example = "2026-12-08T08:25:00Z")
    private Instant checkIn;

    @Schema(description = "Heure de départ, absente tant que l'employé n'est pas reparti",
            example = "2026-12-08T17:40:00Z")
    private Instant checkOut;

    @Schema(description = "Minutes de retard, comptées depuis le début de journée au-delà de la tolérance",
            example = "25")
    private int lateMinutes;

    @Schema(description = "Minutes travaillées, pause déjeuner déduite ; connues au départ", example = "495")
    private Integer workedMinutes;

    @Schema(description = "Minutes au-delà de la journée normale (toutes un jour non ouvré) ; connues au départ",
            example = "15")
    private Integer overtimeMinutes;
}
