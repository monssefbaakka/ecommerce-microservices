package com.monssef.hrservice.contract;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContractTest {

    private static final LocalDate JAN_1 = LocalDate.of(2025, 1, 1);
    private static final LocalDate JUN_30 = LocalDate.of(2025, 6, 30);

    @Test
    void overlaps_shouldBeTrue_whenTheDatesShareADay() {
        Contract contract = contract(JAN_1, JUN_30);

        assertThat(contract.overlaps(LocalDate.of(2025, 6, 30), LocalDate.of(2025, 12, 31))).isTrue(); // last day
        assertThat(contract.overlaps(LocalDate.of(2024, 6, 1), JAN_1)).isTrue();                     // first day
        assertThat(contract.overlaps(LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 31))).isTrue(); // inside
        assertThat(contract.overlaps(LocalDate.of(2024, 1, 1), null)).isTrue();                      // open, before
    }

    @Test
    void overlaps_shouldBeFalse_whenOneEndsTheDayBeforeTheOtherStarts() {
        Contract contract = contract(JAN_1, JUN_30);

        assertThat(contract.overlaps(LocalDate.of(2025, 7, 1), null)).isFalse();
        assertThat(contract.overlaps(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31))).isFalse();
    }

    @Test
    void overlaps_shouldTreatAMissingEndAsForever() {
        Contract permanent = contract(JAN_1, null);

        assertThat(permanent.overlaps(LocalDate.of(2040, 1, 1), LocalDate.of(2040, 12, 31))).isTrue();
        assertThat(permanent.overlaps(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31))).isFalse();
    }

    @Test
    void runsAfter_shouldCompareTheLastDay() {
        assertThat(contract(JAN_1, null).runsAfter(JUN_30)).isTrue();
        assertThat(contract(JAN_1, JUN_30).runsAfter(LocalDate.of(2025, 6, 29))).isTrue();
        assertThat(contract(JAN_1, JUN_30).runsAfter(JUN_30)).isFalse();
    }

    @Test
    void endOn_shouldSetTheEndOfAPermanentContract() {
        Contract permanent = contract(JAN_1, null);

        permanent.endOn(JUN_30);

        assertThat(permanent.getEndDate()).isEqualTo(JUN_30);
    }

    @Test
    void endOn_shouldAllowEndingOnTheFirstDay() {
        Contract contract = contract(JAN_1, JUN_30);

        contract.endOn(JAN_1);

        assertThat(contract.getEndDate()).isEqualTo(JAN_1);
    }

    @Test
    void endOn_shouldRefuseADateBeforeTheStart() {
        Contract contract = contract(JAN_1, JUN_30);

        assertThatThrownBy(() -> contract.endOn(LocalDate.of(2024, 12, 31)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(contract.getEndDate()).isEqualTo(JUN_30);
    }

    @Test
    void endOn_shouldRefuseToRunTheContractLonger() {
        Contract contract = contract(JAN_1, JUN_30);

        assertThatThrownBy(() -> contract.endOn(LocalDate.of(2025, 7, 1)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("it can only be shortened")
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT));
    }

    static Contract contract(LocalDate start, LocalDate end) {
        Contract contract = new Contract();
        contract.setId(1L);
        contract.setType(end == null ? ContractType.PERMANENT : ContractType.FIXED_TERM);
        contract.setStartDate(start);
        contract.setEndDate(end);
        return contract;
    }
}
