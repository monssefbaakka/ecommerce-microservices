package com.monssef.hrservice.calendar;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Tells the working days from the others: neither a week-end day nor a public holiday. Plain Java, without
 * Spring: the dates come from the configuration (CalendarConfig), the unit tests give their own.
 */
public class WorkingDayCalendar {

    private final Set<DayOfWeek> weekend;
    private final Set<MonthDay> yearlyHolidays;
    private final Set<LocalDate> holidays;

    /**
     * @param weekend        the days nobody works, every week
     * @param yearlyHolidays the holidays on the same day every year (Gregorian calendar)
     * @param holidays       the holidays on a date of their own each year (Hijri calendar)
     */
    public WorkingDayCalendar(Set<DayOfWeek> weekend, Set<MonthDay> yearlyHolidays, Set<LocalDate> holidays) {
        this.weekend = Set.copyOf(weekend);
        this.yearlyHolidays = Set.copyOf(yearlyHolidays);
        this.holidays = Set.copyOf(holidays);
    }

    public boolean isWorkingDay(LocalDate date) {
        return !weekend.contains(date.getDayOfWeek())
                && !yearlyHolidays.contains(MonthDay.from(date))
                && !holidays.contains(date);
    }

    /**
     * The working days from start to end (both included), counted per calendar year: a leave from late
     * December to early January takes days from the balance of each year. Years without a working day are left
     * out, the map is empty when there is none at all.
     */
    public SortedMap<Integer, Integer> workingDaysByYear(LocalDate start, LocalDate end) {
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("end %s is before start %s".formatted(end, start));
        }
        SortedMap<Integer, Integer> days = new TreeMap<>();
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            if (isWorkingDay(date)) {
                days.merge(date.getYear(), 1, Integer::sum);
            }
        }
        return days;
    }

    public int workingDays(LocalDate start, LocalDate end) {
        return workingDaysByYear(start, end).values().stream().mapToInt(Integer::intValue).sum();
    }
}
