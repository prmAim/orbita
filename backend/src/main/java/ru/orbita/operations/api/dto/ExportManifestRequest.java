package ru.orbita.operations.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ExportManifestRequest(@NotBlank @Size(max = 500) String executionId) {}
