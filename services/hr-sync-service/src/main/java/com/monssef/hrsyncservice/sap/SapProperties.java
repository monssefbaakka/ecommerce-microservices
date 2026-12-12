package com.monssef.hrsyncservice.sap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Where SAP SuccessFactors is and how to log in to it, under sap in application.yml. The profile mock (the default)
 * points to the WireMock container and its fake credentials, the profile sap to a real tenant through the SAP_*
 * variables. A missing value stops the service at startup.
 *
 * @param baseUrl          the API server of the tenant, e.g. https://api4.successfactors.com (no /odata/v2)
 * @param companyId        the company id of the tenant
 * @param clientId         the API key of the OAuth2 client registered in SuccessFactors
 * @param userId           the technical user the calls are made as
 * @param privateKey       the private key of the OAuth2 client (X.509 certificate registered with it), Base64
 * @param pageSize         the employments asked for in one page; SuccessFactors gives the next page in __next
 * @param tokenRenewBefore a token is renewed this long before it expires, never used up to the last second
 * @param hire             the values of the tenant a new hire is written to SAP with
 */
@Validated
@ConfigurationProperties("sap")
public record SapProperties(
        @NotBlank String baseUrl,
        @NotBlank String companyId,
        @NotBlank String clientId,
        @NotBlank String userId,
        @NotBlank String privateKey,
        @Min(1) @Max(1000) int pageSize,
        @NotNull Duration connectTimeout,
        @NotNull Duration readTimeout,
        @NotNull Duration tokenRenewBefore,
        @NotNull @Valid Hire hire) {

    /**
     * What SuccessFactors needs for a hire and hr-service does not hold: codes of the tenant, set by its administrator.
     *
     * @param company     the legal entity of the EmpJob (FOCompany external code)
     * @param eventReason the reason of the hire event (FOEventReason external code), e.g. HIRNEW
     * @param emailType   the picklist option of a business email in PerEmail.emailType
     */
    public record Hire(@NotBlank String company, @NotBlank String eventReason, @NotBlank String emailType) {
    }
}
