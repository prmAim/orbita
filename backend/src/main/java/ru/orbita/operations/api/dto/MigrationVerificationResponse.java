package ru.orbita.operations.api.dto;

import java.time.Instant;
import java.util.UUID;
import ru.orbita.operations.MigrationService;

public record MigrationVerificationResponse(
    UUID id,
    Instant checkedAt,
    String manifestHash,
    boolean journalMatches,
    boolean settingsMatches,
    boolean executionMatches,
    boolean calculationMatches,
    String detail) {
  public static MigrationVerificationResponse from(MigrationService.Verification value) {
    return new MigrationVerificationResponse(
        value.id(),
        value.checkedAt(),
        value.manifestHash(),
        value.journalMatches(),
        value.settingsMatches(),
        value.executionMatches(),
        value.calculationMatches(),
        value.detail());
  }
}
