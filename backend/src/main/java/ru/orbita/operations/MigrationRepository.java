package ru.orbita.operations;

import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;

/** Persistence port; snapshot boundaries and fingerprints belong to MigrationService. */
public interface MigrationRepository {
  record JournalEntry(
      long id, Instant occurredAt, String category, String instrument, String detail) {}

  record VerificationRecord(
      UUID id,
      Instant checkedAt,
      String manifestHash,
      boolean journalMatches,
      boolean settingsMatches,
      boolean executionMatches,
      boolean calculationMatches,
      String detail) {}

  boolean liveAccepted();

  long journalBoundary();

  /** Visits the ordered prefix synchronously; JDBC resources never escape the adapter. */
  void visitJournal(long boundary, Consumer<JournalEntry> visitor);

  void saveVerification(String executionId, VerificationRecord proof);

  List<VerificationRecord> verifications();
}
