package ru.orbita.account.api.dto;

public record AssetResponse(
    String id,
    String instrumentId,
    String ticker,
    String name,
    String state,
    String reason,
    String journalId,
    String copiedLots,
    String manualLots,
    String brokerLots,
    String lastExecutionAt,
    String lastExecutionId,
    String lastOrderId,
    PriceResponse executionPrice,
    String updatedAt,
    boolean complete) {}
