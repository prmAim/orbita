package ru.orbita.account.api.dto;

public record FreshnessResponse(
    String status,
    java.time.Instant lastAttemptAt,
    java.time.Instant lastSuccessAt,
    java.time.Instant from,
    java.time.Instant through,
    boolean complete,
    String detail) {}
