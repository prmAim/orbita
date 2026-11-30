package ru.orbita.account.api.dto;

public record PriceResponse(
    String value, String currency, String unit, String status, String reason) {}
