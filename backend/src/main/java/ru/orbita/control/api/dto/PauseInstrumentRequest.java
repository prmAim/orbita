package ru.orbita.control.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PauseInstrumentRequest(@NotBlank @Size(max = 1000) String text) {}
