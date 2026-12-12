package com.monssef.hrsyncservice.sap;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class EmpEmploymentReaderTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void read_shouldTakeEachFieldFromItsNavigation() {
        SapEmployee employee = EmpEmploymentReader.read(json.readTree("""
                {"__metadata":{"uri":"EmpEmployment(personIdExternal='E002',userId='E002')"},
                 "userId":"E002","startDate":"/Date(1709251200000)/","endDate":"/Date(1767139200000)/",
                 "userNav":{"email":"salma.idrissi@example.com"},
                 "personNav":{"personalInfoNav":{"results":[{"firstName":"Salma","lastName":"Idrissi"}]}},
                 "jobInfoNav":{"results":[{"department":"FIN","jobCode":"ACC","managerId":"E001"}]}}
                """));

        assertThat(employee).isEqualTo(new SapEmployee("E002", "Salma", "Idrissi", "salma.idrissi@example.com",
                LocalDate.of(2024, 3, 1), LocalDate.of(2025, 12, 31), "FIN", "ACC", "E001"));
    }

    @Test
    void read_shouldTakeTheRecordOfToday_theFirstOfAnEffectiveDatedList() {
        SapEmployee employee = EmpEmploymentReader.read(json.readTree("""
                {"userId":"E002",
                 "personNav":{"personalInfoNav":{"results":[{"firstName":"Salma","lastName":"Idrissi"},
                                                            {"firstName":"Old","lastName":"Name"}]}},
                 "jobInfoNav":{"results":[{"department":"FIN"},{"department":"OPS"}]}}
                """));

        assertThat(employee.firstName()).isEqualTo("Salma");
        assertThat(employee.departmentCode()).isEqualTo("FIN");
    }

    @Test
    void read_shouldLeaveMissingNullAndBlankValuesNull_forTheMapperToJudge() {
        SapEmployee employee = EmpEmploymentReader.read(json.readTree("""
                {"userId":" E002 ","startDate":null,"userNav":{"email":"  "},
                 "personNav":{"personalInfoNav":{"results":[]}},
                 "jobInfoNav":{"results":[{"department":"FIN","managerId":null}]}}
                """));

        assertThat(employee).isEqualTo(new SapEmployee("E002", null, null, null, null, null, "FIN", null, null));
    }
}
