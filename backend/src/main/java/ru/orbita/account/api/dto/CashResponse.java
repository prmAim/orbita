package ru.orbita.account.api.dto;

public record CashResponse(
    String currency,
    String total,
    String available,
    String blocked,
    String reportedMoney,
    String bankAt,
    java.time.Instant updatedAt,
    String source,
    String limitation,
    String freshness) {}
