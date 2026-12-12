package com.ranen.ranen.notifications;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DailySpend(LocalDate day, int smsSent, int plotNotices, long parts, BigDecimal costKes) {
}
