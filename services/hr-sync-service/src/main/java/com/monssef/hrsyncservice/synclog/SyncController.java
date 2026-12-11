package com.monssef.hrsyncservice.synclog;

import com.monssef.hrsyncservice.config.OpenApiConfig;
import com.monssef.hrsyncservice.sync.EmployeeImport;
import com.monssef.hrsyncservice.synclog.dto.SyncLogDTO;
import com.monssef.hrsyncservice.synclog.dto.SyncLogSummaryDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

// HR_ADMIN only (SecurityConfig)
@RestController
@RequestMapping("/api/sync")
@RequiredArgsConstructor
@Tag(name = "Synchronisation SAP", description = "Import des employés de SAP SuccessFactors et journal des synchronisations")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
public class SyncController {

    private final EmployeeImport employeeImport;
    private final SyncLogService logs;

    @PostMapping("/import")
    @Operation(summary = "Lancer un import des employés de SAP",
            description = "L'import tourne en arrière-plan : la réponse donne sa ligne du journal (RUNNING), à suivre "
                    + "avec GET /api/sync/logs/{id}.")
    @ApiResponse(responseCode = "202", description = "Import lancé")
    @ApiResponse(responseCode = "409", description = "Un import est déjà en cours")
    public ResponseEntity<SyncLogDTO> startImport(Authentication authentication) {
        Long id = employeeImport.start(SyncTrigger.MANUAL, authentication.getName());
        return ResponseEntity.accepted().location(URI.create("/api/sync/logs/" + id)).body(logs.find(id));
    }

    @GetMapping("/logs")
    @Operation(summary = "Journal des synchronisations, les plus récentes d'abord")
    public Page<SyncLogSummaryDTO> search(@RequestParam(required = false) SyncDirection direction,
                                          @RequestParam(required = false) SyncStatus status,
                                          @PageableDefault(size = 20, sort = "startedAt", direction = Sort.Direction.DESC)
                                          Pageable pageable) {
        return logs.search(direction, status, pageable);
    }

    @GetMapping("/logs/{id}")
    @Operation(summary = "Une synchronisation, avec chaque employé en erreur et la raison")
    @ApiResponse(responseCode = "404", description = "Synchronisation introuvable")
    public SyncLogDTO find(@PathVariable Long id) {
        return logs.find(id);
    }
}
