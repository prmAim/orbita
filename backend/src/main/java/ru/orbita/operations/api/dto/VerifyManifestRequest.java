package ru.orbita.operations.api.dto;

import ru.orbita.operations.MigrationService;

public record VerifyManifestRequest(
    int formatVersion,
    String executionId,
    String algorithmVersion,
    long journalBoundary,
    String journalHash,
    String settingsHash,
    String executionHash,
    String calculationHash,
    java.time.Instant recordedAt) {
  public MigrationService.Manifest toManifest() {
    return new MigrationService.Manifest(
        formatVersion,
        executionId,
        algorithmVersion,
        journalBoundary,
        journalHash,
        settingsHash,
        executionHash,
        calculationHash,
        recordedAt);
  }
}
