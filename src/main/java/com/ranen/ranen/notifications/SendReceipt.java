package com.ranen.ranen.notifications;

import java.math.BigDecimal;

public record SendReceipt(String providerRef, BigDecimal cost, Integer parts) {
}
