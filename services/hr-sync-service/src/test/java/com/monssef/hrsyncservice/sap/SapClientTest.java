package com.monssef.hrsyncservice.sap;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.monssef.hrsyncservice.support.TestClock;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The SAP client over real HTTP against a fake SuccessFactors (WireMock): the OAuth2 token, the paging, the reference
 * data and what comes out of a failure. Real circuit breaker and retries, without waiting between attempts.
 */
class SapClientTest {

    private static final String TOKEN_BODY = "{\"access_token\":\"token-1\",\"token_type\":\"Bearer\",\"expires_in\":86400}";

    @RegisterExtension
    static WireMockExtension sap = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    private final TestClock clock = new TestClock();
    private SapTokenProvider tokens;
    private SapClient client;

    @BeforeEach
    void setUp() {
        clock.setTo("2026-12-11T08:00:00");
        SapProperties properties = new SapProperties(sap.baseUrl(), "ACME", "client-1", "sfapi", "cHJpdmF0ZS1rZXk=", 2,
                Duration.ofSeconds(2), Duration.ofSeconds(2), Duration.ofMinutes(5),
                new SapProperties.Hire("ACME_MA", "HIRNEW", "B"));
        RestClient http = RestClient.builder().requestFactory(SapConfig.requestFactory(properties)).build();
        SapCalls calls = new SapCalls(
                CircuitBreaker.of("sap", CircuitBreakerConfig.custom().slidingWindowSize(100).minimumNumberOfCalls(100).build()),
                Retry.of("sap", RetryConfig.custom().maxAttempts(3).waitDuration(Duration.ofMillis(1))
                        .retryOnException(new SapRetryable()).build()));
        tokens = new SapTokenProvider(http, properties, clock);
        client = new SapClient(http, tokens, calls, properties);

        sap.stubFor(post("/oauth/idp").willReturn(ok("PHNhbWw+YXNzZXJ0aW9uPC9zYW1sPg==")));
        sap.stubFor(post("/oauth/token").willReturn(okJson(TOKEN_BODY)));
    }

    @Test
    void employees_shouldLogInWithTheSamlAssertion_andSendTheToken() {
        stubEmployments("[" + salma() + "]", null);

        client.employees();

        sap.verify(postRequestedFor(urlEqualTo("/oauth/idp"))
                .withFormParam("client_id", equalTo("client-1"))
                .withFormParam("user_id", equalTo("sfapi"))
                .withFormParam("token_url", equalTo(sap.baseUrl() + "/oauth/token"))
                .withFormParam("private_key", equalTo("cHJpdmF0ZS1rZXk=")));
        sap.verify(postRequestedFor(urlEqualTo("/oauth/token"))
                .withFormParam("client_id", equalTo("client-1"))
                .withFormParam("company_id", equalTo("ACME"))
                .withFormParam("grant_type", equalTo("urn:ietf:params:oauth:grant-type:saml2-bearer"))
                .withFormParam("assertion", equalTo("PHNhbWw+YXNzZXJ0aW9uPC9zYW1sPg==")));
        sap.verify(getRequestedFor(urlPathEqualTo("/odata/v2/EmpEmployment"))
                .withHeader("Authorization", equalTo("Bearer token-1"))
                .withQueryParam("$format", equalTo("json"))
                .withQueryParam("$select", equalTo(SapClient.EMPLOYMENT_SELECT))
                .withQueryParam("$expand", equalTo(SapClient.EMPLOYMENT_EXPAND))
                .withQueryParam("paging", equalTo("snapshot"))
                .withQueryParam("customPageSize", equalTo("2")));
    }

    @Test
    void employees_shouldFollowNextUntilTheLastPage() {
        sap.stubFor(get(urlPathEqualTo("/odata/v2/EmpEmployment")).withQueryParam("$skiptoken", absent())
                .willReturn(okJson(page("[" + salma() + "," + employment("E003") + "]",
                        sap.baseUrl() + "/odata/v2/EmpEmployment?$skiptoken=page2"))));
        sap.stubFor(get(urlPathEqualTo("/odata/v2/EmpEmployment")).withQueryParam("$skiptoken", equalTo("page2"))
                .willReturn(okJson(page("[" + employment("E004") + "]", null))));

        List<SapEmployee> employees = client.employees();

        assertThat(employees).extracting(SapEmployee::userId).containsExactly("E002", "E003", "E004");
        assertThat(employees.getFirst()).isEqualTo(new SapEmployee("E002", "Salma", "Idrissi",
                "salma.idrissi@example.com", LocalDate.of(2024, 3, 1), null, "FIN", "ACC", "E001"));
        // One token for the whole import
        sap.verify(1, postRequestedFor(urlEqualTo("/oauth/token")));
    }

    @Test
    void employees_shouldRefuseANextPageOnAnotherServer_withoutSendingTheTokenThere() {
        stubEmployments("[" + salma() + "]", "https://attacker.example.com/odata/v2/EmpEmployment?$skiptoken=x");

        assertThatThrownBy(() -> client.employees())
                .isInstanceOf(SapRejectedException.class)
                .hasMessageContaining("another server");
    }

    @Test
    void employees_shouldStop_whenTheNextPageIsTheSamePage() {
        String self = sap.baseUrl() + "/odata/v2/EmpEmployment?$skiptoken=loop";
        sap.stubFor(get(urlPathEqualTo("/odata/v2/EmpEmployment")).withQueryParam("$skiptoken", absent())
                .willReturn(okJson(page("[]", self))));
        sap.stubFor(get(urlPathEqualTo("/odata/v2/EmpEmployment")).withQueryParam("$skiptoken", equalTo("loop"))
                .willReturn(okJson(page("[]", self))));

        assertThatThrownBy(() -> client.employees())
                .isInstanceOf(SapRejectedException.class)
                .hasMessageContaining("same page");
    }

    @Test
    void token_shouldBeKeptUntilShortlyBeforeItExpires() {
        stubEmployments("[]", null);

        client.employees();
        clock.advance(Duration.ofHours(23).plusMinutes(54));
        client.employees();
        sap.verify(1, postRequestedFor(urlEqualTo("/oauth/token")));

        // 24 h - 5 min: renewed before SAP refuses it
        clock.advance(Duration.ofMinutes(1));
        client.employees();
        sap.verify(2, postRequestedFor(urlEqualTo("/oauth/token")));
    }

    @Test
    void aRefusedToken_shouldBeAskedForAgain_andTheRequestSentAgainWithIt() {
        sap.stubFor(post("/oauth/token").inScenario("token").willReturn(okJson(TOKEN_BODY)).willSetStateTo("renewed"));
        sap.stubFor(post("/oauth/token").inScenario("token").whenScenarioStateIs("renewed")
                .willReturn(okJson("{\"access_token\":\"token-2\",\"expires_in\":86400}")));
        sap.stubFor(get(urlPathEqualTo("/odata/v2/EmpEmployment")).withHeader("Authorization", equalTo("Bearer token-1"))
                .willReturn(unauthorized()));
        sap.stubFor(get(urlPathEqualTo("/odata/v2/EmpEmployment")).withHeader("Authorization", equalTo("Bearer token-2"))
                .willReturn(okJson(page("[" + salma() + "]", null))));

        assertThat(client.employees()).hasSize(1);
        sap.verify(2, postRequestedFor(urlEqualTo("/oauth/token")));
    }

    @Test
    void wrongCredentials_shouldMakeSapUnavailable_notTheData() {
        sap.stubFor(post("/oauth/token").willReturn(aResponse().withStatus(401)
                .withBody("{\"errorMessage\":\"Invalid SAML assertion\"}")));

        assertThatThrownBy(() -> client.employees())
                .isInstanceOf(SapUnavailableException.class)
                .hasMessageContaining("answered 401");
    }

    @Test
    void aFailureOfSap_shouldBeSentAgain_thenMakeSapUnavailable() {
        sap.stubFor(get(urlPathEqualTo("/odata/v2/EmpEmployment")).willReturn(serverError()));

        assertThatThrownBy(() -> client.employees())
                .isInstanceOf(SapUnavailableException.class)
                .hasMessageContaining("GET EmpEmployment answered 500");
        sap.verify(3, getRequestedFor(urlPathEqualTo("/odata/v2/EmpEmployment")));
    }

    @Test
    void aTimeout_shouldMakeSapUnavailable_withoutSendingAgain() {
        sap.stubFor(get(urlPathEqualTo("/odata/v2/EmpEmployment")).willReturn(okJson(page("[]", null))
                .withFixedDelay(3000)));

        assertThatThrownBy(() -> client.employees())
                .isInstanceOf(SapUnavailableException.class)
                .hasMessageContaining("did not answer");
        sap.verify(1, getRequestedFor(urlPathEqualTo("/odata/v2/EmpEmployment")));
    }

    @Test
    void aBadRequest_shouldBeRejected_withTheMessageOfSap() {
        sap.stubFor(get(urlPathEqualTo("/odata/v2/EmpEmployment")).willReturn(aResponse().withStatus(400)
                .withBody("{\"error\":{\"code\":\"COE_PROPERTY_NOT_FOUND\",\"message\":{\"value\":\"Invalid property names\"}}}")));

        assertThatThrownBy(() -> client.employees())
                .isInstanceOf(SapRejectedException.class)
                .hasMessageContaining("refused by SAP (400)")
                .hasMessageContaining("Invalid property names");
        sap.verify(1, getRequestedFor(urlPathEqualTo("/odata/v2/EmpEmployment")));
    }

    @Test
    void departmentName_shouldFilterByExternalCode() {
        sap.stubFor(get(urlPathEqualTo("/odata/v2/FODepartment"))
                .withQueryParam("$filter", equalTo("externalCode eq 'FIN'"))
                .withQueryParam("$select", equalTo("externalCode,name"))
                .willReturn(okJson(page("[{\"externalCode\":\"FIN\",\"name\":\"Finance\"}]", null))));

        assertThat(client.departmentName("FIN")).contains("Finance");
    }

    @Test
    void jobTitle_shouldBeEmpty_whenSapDoesNotKnowTheCode() {
        sap.stubFor(get(urlPathEqualTo("/odata/v2/FOJobCode")).willReturn(okJson(page("[]", null))));

        assertThat(client.jobTitle("NOPE")).isEmpty();
    }

    @Test
    void userExists_shouldBeTrue_whenSapHasTheUser() {
        sap.stubFor(get(urlPathEqualTo("/odata/v2/User('E002')"))
                .willReturn(okJson("{\"d\":{\"userId\":\"E002\"}}")));

        assertThat(client.userExists("E002")).isTrue();
        sap.verify(getRequestedFor(urlPathEqualTo("/odata/v2/User('E002')")).withQueryParam("$select", equalTo("userId")));
    }

    @Test
    void userExists_shouldBeFalse_onA404_withoutSendingAgain() {
        sap.stubFor(get(urlPathEqualTo("/odata/v2/User('E009')")).willReturn(notFound()));

        assertThat(client.userExists("E009")).isFalse();
        sap.verify(1, getRequestedFor(urlPathEqualTo("/odata/v2/User('E009')")));
    }

    @Test
    void upsert_shouldPostTheEntitiesInTheirOrder() {
        sap.stubFor(post(urlPathEqualTo("/odata/v2/upsert")).willReturn(okJson("""
                {"d":[{"key":"User/userId=E002","status":"OK","editStatus":"INSERTED","httpCode":201},
                      {"key":"PerPerson/personIdExternal=E002","status":"OK","editStatus":"INSERTED","httpCode":201}]}
                """)));

        client.upsert(List.of(
                java.util.Map.of("__metadata", java.util.Map.of("uri", "User('E002')"), "userId", "E002"),
                java.util.Map.of("__metadata", java.util.Map.of("uri", "PerPerson('E002')"), "personIdExternal", "E002")));

        sap.verify(postRequestedFor(urlPathEqualTo("/odata/v2/upsert"))
                .withQueryParam("$format", equalTo("json"))
                .withHeader("Authorization", equalTo("Bearer token-1"))
                .withRequestBody(equalToJson("""
                        [{"__metadata":{"uri":"User('E002')"},"userId":"E002"},
                         {"__metadata":{"uri":"PerPerson('E002')"},"personIdExternal":"E002"}]
                        """)));
    }

    @Test
    void upsert_shouldBeRejected_whenAnEntityIsInError_evenWithA200() {
        sap.stubFor(post(urlPathEqualTo("/odata/v2/upsert")).willReturn(okJson("""
                {"d":[{"key":"User/userId=E002","status":"OK"},
                      {"key":"EmpJob/userId=E002","status":"ERROR","message":"Invalid department FIN2","httpCode":500}]}
                """)));

        assertThatThrownBy(() -> client.upsert(List.of(java.util.Map.of("userId", "E002"))))
                .isInstanceOf(SapRejectedException.class)
                .hasMessage("Upsert refused by SAP: EmpJob/userId=E002: Invalid department FIN2");
    }

    @Test
    void upsert_shouldBeRejected_whenTheAnswerHasNoStatus() {
        sap.stubFor(post(urlPathEqualTo("/odata/v2/upsert")).willReturn(okJson("{\"d\":[]}")));

        assertThatThrownBy(() -> client.upsert(List.of(java.util.Map.of("userId", "E002"))))
                .isInstanceOf(SapRejectedException.class)
                .hasMessageContaining("no status in the answer");
    }

    @Test
    void literal_shouldDoubleTheQuotes_soACodeCannotChangeTheFilter() {
        assertThat(SapClient.literal("O'Brien")).isEqualTo("'O''Brien'");
        assertThat(SapClient.literal("x' or 1 eq 1 or 'y")).isEqualTo("'x'' or 1 eq 1 or ''y'");
    }

    private void stubEmployments(String results, String next) {
        sap.stubFor(get(urlPathEqualTo("/odata/v2/EmpEmployment")).willReturn(okJson(page(results, next))));
    }

    private static String page(String results, String next) {
        return "{\"d\":{\"results\":" + results + (next == null ? "" : ",\"__next\":\"" + next + "\"") + "}}";
    }

    private static String salma() {
        return """
                {"userId":"E002","startDate":"/Date(1709251200000)/","endDate":null,
                 "userNav":{"email":"salma.idrissi@example.com"},
                 "personNav":{"personalInfoNav":{"results":[{"firstName":"Salma","lastName":"Idrissi"}]}},
                 "jobInfoNav":{"results":[{"department":"FIN","jobCode":"ACC","managerId":"E001"}]}}
                """;
    }

    private static String employment(String userId) {
        return "{\"userId\":\"" + userId + "\"}";
    }
}
