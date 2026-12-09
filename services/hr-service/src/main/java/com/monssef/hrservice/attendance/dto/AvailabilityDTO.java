package com.monssef.hrservice.attendance.dto;

import com.monssef.hrservice.attendance.AvailabilityReason;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Schema(description = "Disponibilité d'un employé un jour donné : présent et pas en congé")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AvailabilityDTO {

    @Schema(description = "Identifiant de l'employé", example = "4")
    private Long employeeId;

    @Schema(description = "Jour demandé", example = "2026-12-08")
    private LocalDate date;

    @Schema(description = "Vrai si l'employé a pointé ce jour-là (et n'est pas reparti, pour aujourd'hui)")
    private boolean available;

    @Schema(description = "PRESENT, CHECKED_OUT, NOT_CHECKED_IN, ON_LEAVE, ABSENT, DAY_OFF ou NOT_EMPLOYED")
    private AvailabilityReason reason;
}
