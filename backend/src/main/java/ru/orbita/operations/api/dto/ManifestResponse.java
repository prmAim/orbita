package ru.orbita.operations.api.dto;

import ru.orbita.operations.MigrationService;

public record ManifestResponse(
    int formatVersion,
    String executionId,
    String algorithmVersion,
    long journalBoundary,
    String journalHash,
    String settingsHash,
    String executionHash,
    String calculationHash,
    java.time.Instant recordedAt) {
  public static ManifestResponse from(MigrationService.Manifest value) {
    return new ManifestResponse(
        value.formatVersion(),
        value.executionId(),
        value.algorithmVersion(),
        value.journalBoundary(),
        value.journalHash(),
        value.settingsHash(),
        value.executionHash(),
        value.calculationHash(),
        value.recordedAt());
  }
}
