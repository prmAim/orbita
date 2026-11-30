package ru.orbita.copy.api.dto;

public record PositionResponse(
    String instrumentId,
    long copiedLots,
    long manualLots,
    String brokerLots,
    java.time.Instant brokerReadAt,
    boolean brokerInventoryQualified) {}
