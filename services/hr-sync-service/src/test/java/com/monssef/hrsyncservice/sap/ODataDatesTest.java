package com.monssef.hrsyncservice.sap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ODataDatesTest {

    @Test
    void parse_shouldReadTheDayOfTheMilliseconds() {
        assertThat(ODataDates.parse("/Date(1709251200000)/")).isEqualTo(LocalDate.of(2024, 3, 1));
    }

    @Test
    void parse_shouldIgnoreTheOffset() {
        assertThat(ODataDates.parse("/Date(1709251200000+0000)/")).isEqualTo(LocalDate.of(2024, 3, 1));
        assertThat(ODataDates.parse("/Date(1709251200000-0500)/")).isEqualTo(LocalDate.of(2024, 3, 1));
    }

    @Test
    void parse_shouldReadADayBefore1970() {
        assertThat(ODataDates.parse("/Date(-86400000)/")).isEqualTo(LocalDate.of(1969, 12, 31));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    void parse_shouldGiveNull_whenThereIsNoDate(String text) {
        assertThat(ODataDates.parse(text)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2024-03-01", "/Date(abc)/", "Date(1709251200000)"})
    void parse_shouldRefuseAnythingElse(String text) {
        assertThatThrownBy(() -> ODataDates.parse(text)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void format_shouldWriteMidnightUtc_andBeReadBack() {
        assertThat(ODataDates.format(LocalDate.of(2024, 3, 1))).isEqualTo("/Date(1709251200000)/");
        assertThat(ODataDates.parse(ODataDates.format(LocalDate.of(2031, 12, 31)))).isEqualTo(LocalDate.of(2031, 12, 31));
    }
}
