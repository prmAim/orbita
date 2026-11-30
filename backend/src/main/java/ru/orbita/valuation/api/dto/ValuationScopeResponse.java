package ru.orbita.valuation.api.dto;

public record ValuationScopeResponse(
    String accountId, String instrumentId, String currency, String purpose) {}
