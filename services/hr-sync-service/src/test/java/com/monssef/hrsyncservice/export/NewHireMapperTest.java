package com.monssef.hrsyncservice.export;

import com.monssef.hrsyncservice.sap.SapProperties;
import org.junit.jupiter.api.Test;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class NewHireMapperTest {

    private final NewHireMapper mapper = new NewHireMapper(new SapProperties("https://api.example.com", "ACME", "c", "u",
            "k", 100, Duration.ofSeconds(1), Duration.ofSeconds(1), Duration.ofMinutes(5),
            new SapProperties.Hire("ACME_MA", "HIRNEW", "B")));

    @Test
    void entities_shouldBeTheSixOfAHire_inTheOrderSapNeedsThem() throws Exception {
        String json = new ObjectMapper().writeValueAsString(mapper.entities(salma("E001")));

        // STRICT: the order of the entities counts, and nothing more is sent
        JSONAssert.assertEquals("""
                [{"__metadata":{"uri":"User('E002')"},"userId":"E002","username":"E002","status":"active",
                  "firstName":"Salma","lastName":"Idrissi","email":"salma.idrissi@example.com",
                  "hireDate":"/Date(1709251200000)/"},
                 {"__metadata":{"uri":"PerPerson('E002')"},"personIdExternal":"E002"},
                 {"__metadata":{"uri":"EmpEmployment(personIdExternal='E002',userId='E002')"},
                  "personIdExternal":"E002","userId":"E002","startDate":"/Date(1709251200000)/"},
                 {"__metadata":{"uri":"EmpJob(seqNumber=1L,startDate=datetime'2024-03-01T00:00:00',userId='E002')"},
                  "userId":"E002","startDate":"/Date(1709251200000)/","seqNumber":"1","company":"ACME_MA",
                  "eventReason":"HIRNEW","department":"FIN","jobTitle":"Comptable","managerId":"E001"},
                 {"__metadata":{"uri":"PerPersonal(personIdExternal='E002',startDate=datetime'2024-03-01T00:00:00')"},
                  "personIdExternal":"E002","startDate":"/Date(1709251200000)/","firstName":"Salma","lastName":"Idrissi"},
                 {"__metadata":{"uri":"PerEmail(emailType='B',personIdExternal='E002')"},
                  "personIdExternal":"E002","emailType":"B","emailAddress":"salma.idrissi@example.com","isPrimary":true}]
                """, json, JSONCompareMode.STRICT);
    }

    @Test
    void entities_shouldSayNoManager_atTheTopOfTheOrganization() {
        assertThat(mapper.entities(salma(null)).get(3)).containsEntry("managerId", "NO_MANAGER");
    }

    private static EmployeeCreated salma(String manager) {
        return new EmployeeCreated(1, "E002", "salma.idrissi@example.com", "Salma", "Idrissi", LocalDate.of(2024, 3, 1),
                "Comptable", "FIN", manager);
    }
}
