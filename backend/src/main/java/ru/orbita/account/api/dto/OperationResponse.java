package ru.orbita.account.api.dto;

import java.util.List;

public record OperationResponse(
    String id,
    String sourceExecutionId,
    String instrumentId,
    String ticker,
    String name,
    String side,
    String time,
    String timeSemantics,
    String sourceLots,
    String coefficient,
    String targetLots,
    String executedLots,
    String skippedLots,
    String result,
    String reason,
    String journalId,
    String origin,
    List<String> orderIds,
    List<FillResponse> fills,
    String lastExecutionAt,
    PriceResponse executionPrice,
    boolean complete) {}
