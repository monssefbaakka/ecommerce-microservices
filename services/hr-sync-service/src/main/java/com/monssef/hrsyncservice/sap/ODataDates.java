package com.monssef.hrsyncservice.sap;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The dates of OData v2 in JSON: "/Date(1709251200000)/", the milliseconds since 1970 at midnight UTC of the day,
 * sometimes with an offset ("/Date(1709251200000+0000)/"). SuccessFactors sends the dates of EmpEmployment and
 * EmpJob (no time of day) this way.
 */
public final class ODataDates {

    private static final Pattern DATE = Pattern.compile("/Date\\((-?\\d+)([+-]\\d{4})?\\)/");

    private ODataDates() {
    }

    // null for null or blank; IllegalArgumentException when it is not an OData date
    public static LocalDate parse(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher matcher = DATE.matcher(text.trim());
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Not an OData date: " + text);
        }
        // The day is the one of the instant in UTC: the offset only says where it was written
        return LocalDate.ofInstant(Instant.ofEpochMilli(Long.parseLong(matcher.group(1))), ZoneOffset.UTC);
    }

    public static String format(LocalDate date) {
        return "/Date(" + date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() + ")/";
    }
}
