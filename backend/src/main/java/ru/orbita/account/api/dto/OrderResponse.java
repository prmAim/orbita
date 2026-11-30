package ru.orbita.account.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

public record OrderResponse(
    String id,
    String brokerOrderId,
    String requestId,
    String instrumentId,
    String ticker,
    String name,
    String side,
    String lots,
    String executedLots,
    String remainingLots,
    String type,
    String createdAt,
    String timeSemantics,
    PriceResponse limitPrice,
    String status,
    String origin,
    boolean cancellationPending,
    List<String> sourceExecutionIds,
    List<FillResponse> fills,
    PriceResponse executionPrice,
    String updatedAt,
    boolean complete,
    String reason,
    @JsonInclude(JsonInclude.Include.NON_NULL) List<String> operationIds) {}
