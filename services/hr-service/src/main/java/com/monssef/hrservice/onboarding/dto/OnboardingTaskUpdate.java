package com.monssef.hrservice.onboarding.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Schema(description = "Coche ou décoche une tâche")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OnboardingTaskUpdate {

    @NotNull(message = "done est obligatoire")
    @Schema(description = "true : faite, false : à refaire", example = "true")
    private Boolean done;
}
