package com.monssef.hrsyncservice.sap;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;

/**
 * The OAuth2 access token of SAP SuccessFactors, kept until shortly before it expires (24 h by default): asked for
 * once a day, not on each call. SuccessFactors gives it for a SAML assertion (grant type saml2-bearer), itself made by
 * its /oauth/idp endpoint from the private key of the OAuth2 client registered in the tenant:
 * <ol>
 *   <li>POST /oauth/idp (client_id, user_id, token_url, private_key): the assertion, Base64;</li>
 *   <li>POST /oauth/token (client_id, company_id, grant_type, assertion): access_token and expires_in.</li>
 * </ol>
 * The private key leaves the service for the tenant only, over HTTPS; neither it nor the token is ever logged.
 * In memory, one per instance: a token is not shared, and losing it on a restart costs two calls.
 */
public class SapTokenProvider {

    static final String SAML2_BEARER = "urn:ietf:params:oauth:grant-type:saml2-bearer";

    private final RestClient http;
    private final SapProperties properties;
    private final Clock clock;

    private String token;
    private Instant renewAt = Instant.MIN;

    public SapTokenProvider(RestClient http, SapProperties properties, Clock clock) {
        this.http = http;
        this.properties = properties;
        this.clock = clock;
    }

    // Synchronized: the import and the queue of new hires never ask for two tokens at the same time
    public synchronized String token() {
        if (token == null || !clock.instant().isBefore(renewAt)) {
            Instant askedAt = clock.instant();
            TokenResponse response = fetch();
            token = response.accessToken();
            renewAt = askedAt.plusSeconds(response.expiresIn()).minus(properties.tokenRenewBefore());
        }
        return token;
    }

    // SAP refused the token (revoked, the tenant restarted): the next call asks for a new one
    public synchronized void invalidate() {
        token = null;
    }

    private TokenResponse fetch() {
        String tokenUrl = properties.baseUrl() + "/oauth/token";
        MultiValueMap<String, String> idp = new LinkedMultiValueMap<>();
        idp.add("client_id", properties.clientId());
        idp.add("user_id", properties.userId());
        idp.add("token_url", tokenUrl);
        idp.add("private_key", properties.privateKey());
        String assertion = http.post().uri(properties.baseUrl() + "/oauth/idp")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(idp)
                .retrieve()
                .body(String.class);

        MultiValueMap<String, String> grant = new LinkedMultiValueMap<>();
        grant.add("client_id", properties.clientId());
        grant.add("company_id", properties.companyId());
        grant.add("grant_type", SAML2_BEARER);
        grant.add("assertion", assertion == null ? "" : assertion.trim());
        TokenResponse response = http.post().uri(tokenUrl)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .body(grant)
                .retrieve()
                .body(TokenResponse.class);
        if (response == null || response.accessToken() == null || response.accessToken().isBlank()) {
            throw new SapUnavailableException("no access token in the answer of /oauth/token");
        }
        return response;
    }

    // expires_in: seconds
    record TokenResponse(@JsonProperty("access_token") String accessToken, @JsonProperty("expires_in") long expiresIn) {
    }
}
