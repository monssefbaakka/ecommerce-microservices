package com.monssef.hrservice.employee;

import org.junit.jupiter.api.Test;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static org.assertj.core.api.Assertions.assertThat;

class EmployeeTest {

    // ceo <- director <- analyst
    private final Employee ceo = employee(1L, "ceo@example.com", null);
    private final Employee director = employee(2L, "director@example.com", ceo);
    private final Employee analyst = employee(3L, "analyst@example.com", director);

    @Test
    void isInChainOf_shouldBeTrueForTheEmployeeThemselves() {
        assertThat(analyst.isInChainOf(analyst)).isTrue();
    }

    @Test
    void isInChainOf_shouldBeTrueForEveryManagerAbove() {
        assertThat(director.isInChainOf(analyst)).isTrue();
        assertThat(ceo.isInChainOf(analyst)).isTrue();
    }

    @Test
    void isInChainOf_shouldBeFalseForSomeoneBelowOrAside() {
        Employee colleague = employee(4L, "colleague@example.com", director);

        assertThat(analyst.isInChainOf(director)).isFalse();
        assertThat(colleague.isInChainOf(analyst)).isFalse();
    }

    @Test
    void newEmployee_shouldBeActive() {
        assertThat(new Employee().isActive()).isTrue();
    }

    @Test
    void fullName_shouldJoinFirstAndLastName() {
        assertThat(ceo.getFullName()).isEqualTo("First1 Last1");
    }
}
