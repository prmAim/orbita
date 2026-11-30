package ru.orbita.time.api.dto;

import java.time.Instant;
import java.util.UUID;
import ru.orbita.time.QualifiedClockEvidenceFile;

public record ClockContextResponse(
    UUID sessionId, String hostId, String collectorId, Instant localUtc, long monotonicNanos) {
  public static ClockContextResponse from(QualifiedClockEvidenceFile.Context value) {
    return new ClockContextResponse(
        value.sessionId(),
        value.hostId(),
        value.collectorId(),
        value.localUtc(),
        value.monotonicNanos());
  }
}
