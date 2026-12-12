package com.monssef.hrsyncservice.support;

import com.github.tomakehurst.wiremock.WireMockServer;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;

// Answers of SAP SuccessFactors for the integration tests, in its OData v2 JSON
public final class FakeSap {

    private FakeSap() {
    }

    public static void logIn(WireMockServer sap) {
        sap.stubFor(post("/oauth/idp").willReturn(ok("PHNhbWw+YXNzZXJ0aW9uPC9zYW1sPg==")));
        sap.stubFor(post("/oauth/token").willReturn(okJson("{\"access_token\":\"it-token\",\"expires_in\":86400}")));
    }

    public static void department(WireMockServer sap, String code, String name) {
        sap.stubFor(get(urlPathEqualTo("/odata/v2/FODepartment"))
                .withQueryParam("$filter", equalTo("externalCode eq '" + code + "'"))
                .willReturn(okJson(page("[{\"externalCode\":\"" + code + "\",\"name\":\"" + name + "\"}]"))));
    }

    public static void jobCode(WireMockServer sap, String code, String name) {
        sap.stubFor(get(urlPathEqualTo("/odata/v2/FOJobCode"))
                .withQueryParam("$filter", equalTo("externalCode eq '" + code + "'"))
                .willReturn(okJson(page("[{\"externalCode\":\"" + code + "\",\"name\":\"" + name + "\"}]"))));
    }

    public static void employments(WireMockServer sap, String... employments) {
        sap.stubFor(get(urlPathEqualTo("/odata/v2/EmpEmployment"))
                .willReturn(okJson(page("[" + String.join(",", employments) + "]"))));
    }

    // An employment hired on 2024-03-01, in FIN, job code ACC; email null for none
    public static String employment(String userId, String email, String managerId) {
        return """
                {"userId":"%s","startDate":"/Date(1709251200000)/","endDate":null,
                 "userNav":{"email":%s},
                 "personNav":{"personalInfoNav":{"results":[{"firstName":"First %s","lastName":"Last %s"}]}},
                 "jobInfoNav":{"results":[{"department":"FIN","jobCode":"ACC","managerId":"%s"}]}}
                """.formatted(userId, email == null ? "null" : "\"" + email + "\"", userId, userId, managerId);
    }

    public static String page(String results) {
        return "{\"d\":{\"results\":" + results + "}}";
    }
}
