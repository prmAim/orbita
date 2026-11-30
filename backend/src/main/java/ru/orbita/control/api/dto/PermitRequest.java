package ru.orbita.control.api.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record PermitRequest(
    @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal rubLimit) {}
