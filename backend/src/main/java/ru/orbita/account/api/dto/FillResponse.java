package ru.orbita.account.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

public record FillResponse(
    String id,
    String orderId,
    String tradeId,
    String instrumentId,
    String side,
    String lots,
    PriceResponse price,
    String executedAt,
    PriceResponse commission,
    String provenance,
    boolean complete,
    @JsonInclude(JsonInclude.Include.NON_NULL) List<String> operationIds) {}
