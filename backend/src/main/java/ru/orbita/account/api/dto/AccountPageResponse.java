package ru.orbita.account.api.dto;

import java.util.List;
import java.util.Map;

public record AccountPageResponse<T>(
    List<T> items,
    long total,
    int page,
    int size,
    String sort,
    String direction,
    Map<String, FreshnessResponse> freshness,
    List<CashResponse> cash) {}
