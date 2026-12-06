package by.bsuir.kinopotok.contracts.model;

import java.math.BigDecimal;

public record PlanView(String code, BigDecimal price, String currency,
                       int periodDays, String maxQuality, boolean active) {
}
