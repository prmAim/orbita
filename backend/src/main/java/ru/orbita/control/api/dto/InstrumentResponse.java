package ru.orbita.control.api.dto;

import ru.orbita.control.ControlService;

public record InstrumentResponse(
    String instrumentId, boolean paused, boolean waiting, boolean reconciled, String reason) {
  public static InstrumentResponse from(ControlService.InstrumentStatus value) {
    return new InstrumentResponse(
        value.instrumentId(), value.paused(), value.waiting(), value.reconciled(), value.reason());
  }
}
