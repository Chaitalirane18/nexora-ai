package com.nexora.analytics;

import com.nexora.common.ApiException;
import java.time.LocalDate;

public record DateRange(LocalDate from, LocalDate to) {
    public static DateRange of(LocalDate from, LocalDate to) {
        LocalDate end = to != null ? to : LocalDate.now();
        LocalDate start = from != null ? from : end.minusMonths(11).withDayOfMonth(1);
        if (start.isAfter(end)) throw ApiException.bad("'from' must be on or before 'to'");
        if (start.isBefore(end.minusYears(10))) throw ApiException.bad("Date range cannot exceed 10 years");
        return new DateRange(start, end);
    }
}
